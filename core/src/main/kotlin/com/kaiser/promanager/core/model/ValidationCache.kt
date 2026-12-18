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
