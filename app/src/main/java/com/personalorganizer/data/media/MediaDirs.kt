package com.personalorganizer.data.media

/** Pastas de `filesDir` com arquivos do usuário. Os mesmos nomes são os prefixos dentro do ZIP de backup. */
object MediaDirs {
    const val PHOTOS = "photos"
    const val EXERCISE_MEDIA = "exercise_media"
    const val PROGRESS_PHOTOS = "progress_photos"
    val ALL = listOf(PHOTOS, EXERCISE_MEDIA, PROGRESS_PHOTOS)
}
