package com.sparkweather.app.widget

/** Which film it is. [content] is that of its [FilmStamp], and [sizes] are those that share it. */
internal data class FilmKey(val widgetId: Int, val content: Int, val sizes: Set<Any>)

/**
 * The last few films, for as long as the app's process lives: one the setup screen has made for its preview,
 * one that was interrupted, and the one of the size before, so that going back to it takes no time.
 * @param bytes how much of the phone's memory a film takes.
 */
internal class FilmShelf<F : Any>(private val mostBytes: Int = MOST_BYTES, private val bytes: (F) -> Int) {
    /** The one used last is at the end. */
    private val films = LinkedHashMap<FilmKey, F>(8, 0.75f, true)

    @Synchronized
    operator fun get(key: FilmKey): F? = films[key]

    inline fun getOrPut(key: FilmKey, make: () -> F): F = get(key) ?: put(key, make())

    /** Returns the one that is there already, if somebody was quicker. */
    @Synchronized
    fun put(key: FilmKey, film: F): F {
        films[key]?.let { return it }
        // What the widget showed before was other weather or another look, and does not come back
        films.keys.removeAll { it.widgetId == key.widgetId && it.content != key.content }
        films[key] = film
        tidy()
        return film
    }

    /** To be called again when a film has grown. The last one stays, however large it is. */
    @Synchronized
    fun tidy() {
        while (films.size > 1 && (films.size > MOST_FILMS || films.values.sumOf(bytes) > mostBytes)) films.remove(films.keys.first())
    }

    @Synchronized
    fun forget(widgetId: Int) {
        films.keys.removeAll { it.widgetId == widgetId }
    }

    companion object {
        const val MOST_FILMS = 4

        /** Two or three films of the finest pixels, and a drawer full of the usual ones. */
        const val MOST_BYTES = 8 * 1024 * 1024
    }
}
