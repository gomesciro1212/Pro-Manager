# Pro Manager (novo) — regras R8 do scaffold.
# O núcleo :core é Kotlin puro sem reflexão/serialização por nome: o codec
# de save e o de pacote são escritos à mão, então nenhuma keep rule é
# necessária hoje. Regra nova entra no mesmo PR que trouxer reflexão,
# serialização ou asset referenciado por nome (skill build/QA).
