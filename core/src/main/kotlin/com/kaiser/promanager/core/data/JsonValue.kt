package com.kaiser.promanager.core.data

/**
 * Valor JSON mínimo do núcleo, sem dependência externa.
 *
 * Existe por dois motivos:
 * 1. o parser do pacote de dados precisa atravessar campos extras de
 *    proveniência que o carregador não interpreta, sem perder o conteúdo;
 * 2. o checksum do pacote é calculado sobre o JSON canônico do arquivo
 *    inteiro (sem o campo de checksum), incluindo esses extras — descartar
 *    os extras na leitura faria o checksum recalculado divergir do arquivo.
 *
 * [JsonNumber] guarda o token original: a forma canônica definida para o
 * pacote (chaves ordenadas, separadores compactos, UTF-8) não normaliza
 * números, então `1.5` continua `1.5` e inteiro continua inteiro.
 */
sealed interface JsonValue {
    object JsonNull : JsonValue

    data class JsonBool(val value: Boolean) : JsonValue

    /** Token numérico original, já validado pela gramática JSON. */
    data class JsonNumber(val raw: String) : JsonValue {
        /** Valor inteiro exato, ou `null` se o token não é inteiro em [Long]. */
        fun toLongOrNull(): Long? {
            // Inteiro JSON: sem fração e sem expoente. "1.0" e "1e2" são
            // números válidos, mas não são o inteiro que o esquema pede.
            if (raw.any { it == '.' || it == 'e' || it == 'E' }) return null
            return raw.toLongOrNull()
        }
    }

    data class JsonString(val value: String) : JsonValue

    data class JsonArray(val items: List<JsonValue>) : JsonValue

    /** Objeto sem chave duplicada (o parser rejeita duplicada). */
    data class JsonObject(val fields: Map<String, JsonValue>) : JsonValue
}
