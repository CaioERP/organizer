package com.personalorganizer.domain.watch

enum class WatchKind(val label: String) {
    MOVIE("Filme"),
    SERIES("Série"),
    BOOK("Livro"),
    PLACE("Lugar"),
    OTHER("Outro"),
}

enum class WatchStatus(val label: String) {
    WANT("Quero"),
    IN_PROGRESS("Em andamento"),
    DONE("Terminei"),
}
