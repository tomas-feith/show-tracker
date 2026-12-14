package com.showtracker.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class MovieRecommendTest {
    private val today = LocalDate.of(2026, 12, 14)

    private val timeTravel = Keyword(1, "time travel")
    private val dystopia = Keyword(2, "dystopia")
    private val heist = Keyword(3, "heist")
    private val adapted = Keyword(4, "based on novel or book")

    private fun movie(
        id: Int,
        voteAverage: Double = 7.0,
        voteCount: Int = 1000,
        releaseDate: String? = "2010-01-01",
        genreIds: List<Int> = emptyList(),
    ) = MovieResult(
        id = id,
        title = "Movie $id",
        releaseDate = releaseDate,
        voteAverage = voteAverage,
        voteCount = voteCount,
        genreIds = genreIds,
    )

    private val profile =
        buildTasteProfile(
            listOf(
                ShowTaste("Dark", listOf(timeTravel, dystopia)),
                ShowTaste("1899", listOf(timeTravel)),
                ShowTaste("Lupin", listOf(heist)),
            ),
        )

    @Test
    fun `keywords shared by more shows rank first, ties in first-met order`() {
        assertEquals(
            listOf("time travel", "dystopia", "heist"),
            profile.keywords.map { it.keyword.name },
        )
        assertEquals(listOf("Dark", "1899"), profile.keywords.first().shows)
    }

    @Test
    fun `keywords about how a title was made are left out of the profile`() {
        // Otherwise "based on novel or book" tops nearly every library and drags in
        // whatever famous adaptation TMDB has, regardless of subject.
        val withNoise =
            buildTasteProfile(
                listOf(
                    ShowTaste("A", listOf(adapted, heist)),
                    ShowTaste("B", listOf(adapted)),
                ),
            )

        assertEquals(listOf("heist"), withNoise.keywords.map { it.keyword.name })
    }

    @Test
    fun `a show listing a keyword twice counts once`() {
        val doubled = buildTasteProfile(listOf(ShowTaste("A", listOf(heist, heist))))
        assertEquals(1.0, doubled.keywords.single().weight, 0.0)
    }

    @Test
    fun `tv genres map onto movie genres, split where tv folds two together`() {
        assertEquals(setOf(878, 14, 18), movieGenresFor(listOf("Sci-Fi & Fantasy", "Drama")))
        assertTrue("reality has no film equivalent", movieGenresFor(listOf("Reality")).isEmpty())
    }

    @Test
    fun `a film reached through more widely shared keywords ranks higher`() {
        val ranked =
            rankMovies(
                profile,
                listOf(
                    KeywordHits(1, listOf(movie(10), movie(11))),
                    KeywordHits(3, listOf(movie(12))),
                    KeywordHits(2, listOf(movie(11))),
                ),
                MovieOptions(),
                today,
            )

        // 11: time travel (2) + dystopia (1); 10: time travel (2); 12: heist (1).
        assertEquals(listOf(11, 10, 12), ranked.map { it.movie.id })
        assertEquals(listOf("time travel", "dystopia"), ranked.first().keywords)
        assertEquals(listOf("Dark", "1899"), ranked.first().becauseOf)
    }

    @Test
    fun `one dominant theme cannot fill the list`() {
        // "time travel" is carried by two shows, "heist" by one. Straight ranking put every
        // time-travel film above the heist film; with diminishing returns the heist film
        // gets its turn once time travel has placed two films.
        val ranked =
            rankMovies(
                profile,
                listOf(
                    KeywordHits(1, (10..14).map { movie(it) }),
                    KeywordHits(3, listOf(movie(20))),
                ),
                MovieOptions(),
                today,
            )

        assertEquals(listOf(10, 11, 20), ranked.take(3).map { it.movie.id })
        assertEquals(6, ranked.size)
    }

    @Test
    fun `several keywords for one theme do not stack up to beat a different theme`() {
        // Three keywords for one theme, each carried by both shows. Summed, a film matching
        // all three scored 6 - three times one match. Discounted it is 2 + 1 + 0.5.
        val theme = listOf(Keyword(1, "superhero"), Keyword(2, "super power"), Keyword(3, "mcu"))
        val stacked = buildTasteProfile(listOf(ShowTaste("A", theme), ShowTaste("B", theme)))
        val ranked =
            rankMovies(
                stacked,
                listOf(
                    KeywordHits(1, listOf(movie(10))),
                    KeywordHits(2, listOf(movie(10))),
                    KeywordHits(3, listOf(movie(10))),
                    KeywordHits(2, listOf(movie(11))),
                ),
                MovieOptions(),
                today,
            )

        val superhero = ranked.first { it.movie.id == 10 }
        assertEquals(3.5, superhero.score / ratingOf(superhero.movie), 1e-9)
    }

    private fun ratingOf(movie: MovieResult): Double =
        weightedRating(movie.voteAverage, movie.voteCount) / 6.5

    @Test
    fun `the same keyword's dated and undated batches count once`() {
        val ranked =
            rankMovies(
                profile,
                listOf(
                    KeywordHits(3, listOf(movie(10))),
                    KeywordHits(3, listOf(movie(10))),
                    KeywordHits(1, listOf(movie(11))),
                ),
                MovieOptions(),
                today,
            )

        assertEquals(listOf(11, 10), ranked.map { it.movie.id })
    }

    @Test
    fun `dismissed films and films outside the chosen genre are dropped`() {
        val ranked =
            rankMovies(
                profile,
                listOf(
                    KeywordHits(
                        1,
                        listOf(
                            movie(10, genreIds = listOf(18)),
                            movie(11, genreIds = listOf(35)),
                            movie(12, genreIds = listOf(18, 35)),
                        ),
                    ),
                ),
                MovieOptions(genreId = 18),
                today,
                exclude = setOf(12),
            )

        assertEquals(listOf(10), ranked.map { it.movie.id })
    }

    @Test
    fun `favouring highly rated films promotes a better film over a closer match`() {
        // 10 matches two keywords' worth of weight but is mediocre; 11 matches one and is
        // excellent. Plain ranking trusts the match; the preference trusts the score.
        val hits =
            listOf(
                KeywordHits(1, listOf(movie(10, voteAverage = 5.5))),
                KeywordHits(3, listOf(movie(10, voteAverage = 5.5), movie(11, voteAverage = 8.6))),
            )

        val plain = rankMovies(profile, hits, MovieOptions(), today)
        val rated = rankMovies(profile, hits, MovieOptions(preferHighlyRated = true), today)

        assertEquals(10, plain.first().movie.id)
        assertEquals(11, rated.first().movie.id)
    }

    @Test
    fun `favouring recent films promotes a new release over an old one`() {
        val hits =
            listOf(
                KeywordHits(
                    1,
                    listOf(
                        movie(10, voteAverage = 7.5, releaseDate = "1985-07-03"),
                        movie(11, voteAverage = 7.0, releaseDate = "2025-03-01"),
                    ),
                ),
            )

        val plain = rankMovies(profile, hits, MovieOptions(), today)
        val recent = rankMovies(profile, hits, MovieOptions(preferRecent = true), today)

        assertEquals(10, plain.first().movie.id)
        assertEquals(11, recent.first().movie.id)
    }

    @Test
    fun `recency is a weighting with a floor, and off means neutral`() {
        val on = MovieOptions(preferRecent = true)
        assertEquals(
            1.0,
            recencyFactor(movie(1, releaseDate = "1950-01-01"), MovieOptions(), today),
            0.0,
        )
        assertEquals(1.0, recencyFactor(movie(1, releaseDate = "2026-12-14"), on, today), 1e-9)
        assertEquals(0.3, recencyFactor(movie(1, releaseDate = null), on, today), 1e-9)
        val old = recencyFactor(movie(1, releaseDate = "1950-01-01"), on, today)
        assertTrue("an old film is demoted, not buried", old > 0.3 && old < 0.31)
    }

    @Test
    fun `genre affinity lifts a film in the library's genres`() {
        val dramaLibrary =
            buildTasteProfile(
                listOf(
                    ShowTaste("A", listOf(heist), genres = listOf("Drama")),
                    ShowTaste("B", listOf(heist), genres = listOf("Drama")),
                ),
            )
        val ranked =
            rankMovies(
                dramaLibrary,
                listOf(
                    KeywordHits(
                        3,
                        listOf(
                            movie(10, genreIds = listOf(35)),
                            movie(11, genreIds = listOf(18)),
                        ),
                    ),
                ),
                MovieOptions(),
                today,
            )

        assertEquals(11, ranked.first().movie.id)
    }

    @Test
    fun `queries ask each keyword once, or twice with recent on`() {
        val plain = movieQueries(profile, MovieOptions(genreId = 18), today)
        assertEquals(3, plain.size)
        assertTrue(plain.all { it.genreId == 18 && it.releasedAfter == null })

        val recent = movieQueries(profile, MovieOptions(preferRecent = true), today)
        assertEquals(6, recent.size)
        assertEquals(3, recent.count { it.releasedAfter == "2018-12-14" })
    }

    @Test
    fun `the reason names two keywords and two shows`() {
        val candidate =
            MovieCandidate(
                movie(1),
                keywords = listOf("time travel", "dystopia", "heist"),
                becauseOf = listOf("Dark", "1899", "Lupin", "Severance"),
                score = 1.0,
            )

        assertEquals(
            "Time travel, dystopia - like Dark, 1899 and 2 others",
            describeMovieReason(candidate),
        )
        assertEquals(
            "Heist - like Lupin",
            describeMovieReason(
                candidate.copy(keywords = listOf("heist"), becauseOf = listOf("Lupin")),
            ),
        )
    }

    @Test
    fun `runtimes read as hours and minutes`() {
        assertEquals("2h 49m", formatMovieRuntime(169))
        assertEquals("52m", formatMovieRuntime(52))
        assertEquals("2h", formatMovieRuntime(120))
        assertEquals(null, formatMovieRuntime(0))
        assertEquals(null, formatMovieRuntime(null))
    }

    private fun rating(
        id: Int,
        liked: Boolean,
        keywords: List<Keyword>? = emptyList(),
        genreIds: List<Int> = emptyList(),
    ) = MovieRating(id, "Film $id", liked, genreIds, keywords, ratedAt = "2026-12-0$id")

    @Test
    fun `a liked film's keyword counts as one more show carrying it`() {
        val liked =
            buildTasteProfile(
                listOf(ShowTaste("Dark", listOf(timeTravel)), ShowTaste("Lupin", listOf(heist))),
                ratings = listOf(rating(1, liked = true, keywords = listOf(heist))),
            )

        assertEquals(listOf("heist", "time travel"), liked.keywords.map { it.keyword.name })
        assertEquals(2.0, liked.keywords.first().weight, 0.0)
        assertEquals(listOf("Film 1"), liked.keywords.first().likedFilms)
    }

    @Test
    fun `keywords only liked films carry join on their own quota`() {
        // Twelve show keywords already fill the show quota; the liked film's own keyword
        // still gets in, which is how a like widens the list rather than only reordering it.
        val showKeywords = (100 until 112).map { Keyword(it, "kw $it") }
        val profile =
            buildTasteProfile(
                listOf(ShowTaste("A", showKeywords), ShowTaste("B", showKeywords)),
                ratings = listOf(rating(1, liked = true, keywords = listOf(heist))),
            )

        assertEquals(13, profile.keywords.size)
        assertTrue(profile.keywords.any { it.keyword == heist && it.shows.isEmpty() })
    }

    @Test
    fun `a disliked film halves the pull of its keywords`() {
        val profile =
            buildTasteProfile(
                listOf(
                    ShowTaste("Dark", listOf(timeTravel)),
                    ShowTaste("1899", listOf(timeTravel)),
                ),
                ratings = listOf(rating(1, liked = false, keywords = listOf(timeTravel))),
            )

        assertEquals(1.0, profile.keywords.single().weight, 1e-9)
    }

    @Test
    fun `a liked film's recommendations are candidates in their own right`() {
        val ranked =
            rankMovies(
                profile,
                hits = listOf(KeywordHits(3, listOf(movie(10)))),
                options = MovieOptions(),
                today = today,
                filmHits = listOf(FilmHits("Interstellar", listOf(movie(20), movie(10)))),
            )

        // 10: heist (1) + Interstellar (2) halved; 20: Interstellar (2).
        assertEquals(setOf(10, 20), ranked.map { it.movie.id }.toSet())
        assertEquals(listOf("Lupin", "Interstellar"), ranked.first { it.movie.id == 10 }.becauseOf)
        val fromFilmOnly = ranked.first { it.movie.id == 20 }
        assertTrue(fromFilmOnly.keywords.isEmpty())
        assertEquals("like Interstellar", describeMovieReason(fromFilmOnly))
    }

    @Test
    fun `genre lean is smoothed and signed`() {
        val lean =
            genreLean(
                listOf(
                    rating(1, liked = true, genreIds = listOf(18)),
                    rating(2, liked = false, genreIds = listOf(27)),
                    rating(3, liked = false, genreIds = listOf(27)),
                ),
            )

        assertEquals(1.0 / 3, lean.getValue(18), 1e-9)
        assertEquals(-0.5, lean.getValue(27), 1e-9)
    }

    @Test
    fun `a liked genre lifts its films and a disliked one sinks them`() {
        val leaning =
            profile.copy(
                genreLean = genreLean(listOf(rating(1, liked = true, genreIds = listOf(35)))),
            )
        val ranked =
            rankMovies(
                leaning,
                listOf(
                    KeywordHits(
                        3,
                        listOf(movie(10, genreIds = listOf(18)), movie(11, genreIds = listOf(35))),
                    ),
                ),
                MovieOptions(),
                today,
            )

        assertEquals(11, ranked.first().movie.id)
    }

    @Test
    fun `the most recent likes seed, newest first, capped`() {
        val ratings = (1..9).map { rating(it, liked = true) } + rating(0, liked = false)
        val seeds =
            likedSeeds(
                ratings +
                    (10..14).map { rating(it, liked = true).copy(ratedAt = "2026-12-1${it - 10}") },
            )

        assertEquals(LIKED_SEED_FILMS, seeds.size)
        assertEquals(14, seeds.first().id)
        assertTrue(seeds.none { !it.liked })
    }
}
