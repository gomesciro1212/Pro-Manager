package com.kaiser.promanager.core.model

/**
 * Cache de validação por identidade para invariantes O(n) sobre coleções
 * grandes (ledger, knowledge, relatórios...).
 *
 * O estado do jogo é imutável por convenção: toda mudança troca a coleção
 * por uma nova instância (`copy` reaproveita a mesma referência quando o
 * campo não muda). Sem cache, cada `copy()` de um estado agregado
 * revalidava coleções de dezenas de milhares de itens que já tinham sido
 * validadas na construção anterior — custo que cresce com os ledgers ao
 * longo da temporada.
 *
 * O cache guarda só as últimas [capacity] instâncias validadas (anel,
 * sem reter histórico além disso): se a coleção é a mesma instância e tem
 * o mesmo tamanho, a invariante — função pura do conteúdo — já foi
 * cobrada e não é repetida. Coleção nova (qualquer mudança real) é sempre
 * validada por inteiro, com as mesmas mensagens de erro. O tamanho entra
 * na chave para mutação acidental com inserção/remoção na mesma instância
 * também revalidar; mutação no lugar com o mesmo tamanho continua fora do
 * contrato de imutabilidade do estado, como já estava (o restante do
 * motor também assume isso ao reaproveitar referências entre cópias).
 */
internal class ValidationCache(private val capacity: Int = 1) {

    private companion object {
        /** Saída máxima da janela para o caminho incremental valer. */
        const val MAX_DISTINCT_DROP: Int = 64
    }

    private val refs = arrayOfNulls<Any>(capacity)
    private val sizes = IntArray(capacity) { -1 }
    private val refs2 = arrayOfNulls<Any>(capacity)
    private val sizes2 = IntArray(capacity) { -1 }
    private val auxes = LongArray(capacity)
    private val auxes2 = LongArray(capacity)

    @Volatile
    private var nextSlot: Int = 0

    /** Executa [validate] salvo se [ref] já foi validado neste cache. */
    inline fun check(ref: Any, size: Int, validate: () -> Unit) {
        if (!isValidated(ref, size)) {
            validate()
            markValidated(ref, size)
        }
    }

    /** Como [check], para invariante que depende de duas coleções. */
    inline fun check2(
        ref: Any,
        size: Int,
        ref2: Any,
        size2: Int,
        validate: () -> Unit,
    ) {
        if (!isValidated2(ref, size, ref2, size2)) {
            validate()
            markValidated2(ref, size, ref2, size2)
        }
    }

    /** Como [check], com dois escalares extras na chave (ex.: id + ano). */
    inline fun checkAux(
        ref: Any,
        size: Int,
        aux: Long,
        aux2: Long,
        validate: () -> Unit,
    ) {
        if (!isValidatedAux(ref, size, aux, aux2)) {
            validate()
            markValidatedAux(ref, size, aux, aux2)
        }
    }

    // Estado do caminho incremental de [checkDistinct]: última lista
    // validada e suas chaves. Retém referências às chaves (strings já
    // presentes nos itens), não cópias do conteúdo.
    private var distinctList: List<*>? = null
    private var distinctSize: Int = -1
    private var distinctKeys: HashSet<Any?>? = null

    /**
     * Distinct de lista que cresce por acréscimo (ledger, relatórios),
     * inclusive com janela deslizante (`takeLast` ao atingir o teto):
     * se [items] compartilha um trecho contíguo de itens idênticos
     * (identidade, na ordem) com a última lista validada neste cache,
     * esse trecho já provou distinct e só as chaves da cauda nova são
     * conferidas contra o conjunto retido, descontadas as chaves dos
     * poucos itens que saíram pela frente/fim. Sem trecho comum (ou
     * saída grande demais), validação completa, mesma mensagem. A
     * conferência do trecho é comparação de referências, sem hash nem
     * construção de chave por item antigo. Mesma ressalva de mutação
     * no lugar do restante do cache (tamanho entra na conferência).
     */
    fun <T, K> checkDistinct(
        items: List<T>,
        message: () -> String,
        key: (T) -> K,
    ) {
        synchronized(this) {
            val cachedList = distinctList
            val cachedKeys = distinctKeys
            if (cachedList === items && distinctSize == items.size &&
                cachedKeys != null
            ) {
                return
            }
            if (cachedList != null && cachedKeys != null &&
                items.isNotEmpty() && distinctSize > 0 &&
                items is RandomAccess && cachedList is RandomAccess
            ) {
                // Onde o primeiro item novo estava na lista cacheada?
                // Acréscimo puro: 0. Janela deslizante: poucos itens.
                var offset = -1
                val first = items[0]
                for (index in 0 until distinctSize) {
                    if (cachedList[index] === first) {
                        offset = index
                        break
                    }
                }
                if (offset in 0..MAX_DISTINCT_DROP) {
                    val overlap = minOf(distinctSize - offset, items.size)
                    val suffixDropped = distinctSize - offset - overlap
                    var overlapMatches = suffixDropped <= MAX_DISTINCT_DROP
                    var index = 0
                    while (overlapMatches && index < overlap) {
                        if (cachedList[offset + index] !== items[index]) {
                            overlapMatches = false
                        }
                        index++
                    }
                    if (overlapMatches) {
                        // Chaves que saíram do trecho retido.
                        val droppedKeys = HashSet<Any?>()
                        for (dropped in 0 until offset) {
                            @Suppress("UNCHECKED_CAST")
                            droppedKeys += key(cachedList[dropped] as T)
                        }
                        for (dropped in offset + overlap until distinctSize) {
                            @Suppress("UNCHECKED_CAST")
                            droppedKeys += key(cachedList[dropped] as T)
                        }
                        // Só a cauda: coleta antes de fundir para uma
                        // duplicada não poluir o conjunto cacheado.
                        val tailKeys = ArrayList<K>(items.size - overlap)
                        val tailSeen = HashSet<K>()
                        for (tail in overlap until items.size) {
                            val itemKey = key(items[tail])
                            if ((itemKey in cachedKeys &&
                                    itemKey !in droppedKeys) ||
                                !tailSeen.add(itemKey)
                            ) {
                                throw IllegalArgumentException(message())
                            }
                            tailKeys += itemKey
                        }
                        cachedKeys.removeAll(droppedKeys)
                        cachedKeys.addAll(tailKeys)
                        distinctList = items
                        distinctSize = items.size
                        return
                    }
                }
            }
            val seen = HashSet<Any?>(items.size * 2)
            for (item in items) {
                if (!seen.add(key(item))) {
                    throw IllegalArgumentException(message())
                }
            }
            distinctList = items
            distinctSize = items.size
            distinctKeys = seen
        }
    }

    @PublishedApi
    internal fun isValidatedAux(ref: Any, size: Int, aux: Long, aux2: Long): Boolean {
        for (i in refs.indices) {
            if (refs[i] === ref && sizes[i] == size && refs2[i] == null &&
                auxes[i] == aux && auxes2[i] == aux2
            ) {
                return true
            }
        }
        return false
    }

    @PublishedApi
    internal fun markValidatedAux(ref: Any, size: Int, aux: Long, aux2: Long) {
        val slot = nextSlot
        nextSlot = (slot + 1) % capacity
        sizes[slot] = size
        refs2[slot] = null
        sizes2[slot] = -1
        auxes[slot] = aux
        auxes2[slot] = aux2
        refs[slot] = ref
    }

    @PublishedApi
    internal fun isValidated(ref: Any, size: Int): Boolean {
        for (i in refs.indices) {
            if (refs[i] === ref && sizes[i] == size && refs2[i] == null &&
                auxes[i] == Long.MIN_VALUE
            ) {
                return true
            }
        }
        return false
    }

    @PublishedApi
    internal fun markValidated(ref: Any, size: Int) {
        val slot = nextSlot
        nextSlot = (slot + 1) % capacity
        sizes[slot] = size
        refs2[slot] = null
        sizes2[slot] = -1
        auxes[slot] = Long.MIN_VALUE
        auxes2[slot] = Long.MIN_VALUE
        refs[slot] = ref
    }

    @PublishedApi
    internal fun isValidated2(ref: Any, size: Int, ref2: Any, size2: Int): Boolean {
        for (i in refs.indices) {
            if (refs[i] === ref && sizes[i] == size &&
                refs2[i] === ref2 && sizes2[i] == size2
            ) {
                return true
            }
        }
        return false
    }

    @PublishedApi
    internal fun markValidated2(ref: Any, size: Int, ref2: Any, size2: Int) {
        val slot = nextSlot
        nextSlot = (slot + 1) % capacity
        sizes[slot] = size
        sizes2[slot] = size2
        refs2[slot] = ref2
        refs[slot] = ref
    }
}

/**
 * Duplicado em lista grande sem materializar `map {}.distinct()`:
 * conjunto pré-dimensionado e falha no primeiro duplicado, com a mesma
 * mensagem que o `require(...distinct...)` produzia.
 */
internal inline fun <T, K> requireDistinctBy(
    items: List<T>,
    message: () -> String,
    key: (T) -> K,
) {
    if (items.size < 2) return
    val seen = HashSet<K>(items.size * 2)
    for (item in items) {
        if (!seen.add(key(item))) throw IllegalArgumentException(message())
    }
}
