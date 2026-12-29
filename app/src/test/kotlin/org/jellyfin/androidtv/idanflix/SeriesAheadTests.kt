package org.jellyfin.androidtv.idanflix

import io.mockk.every
import io.mockk.mockk
import org.jellyfin.androidtv.idanflix.data.ahead
import org.jellyfin.androidtv.idanflix.data.Airs
import org.jellyfin.androidtv.idanflix.data.expected
import org.jellyfin.androidtv.idanflix.data.standing
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemKind
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.time.LocalDate

class SeriesAheadTests {
	private val today = LocalDate.of(2026, 12, 28)

	private fun episode(season: Int, number: Int, day: LocalDate? = null) = mockk<BaseItemDto> {
		every { parentIndexNumber } returns season
		every { indexNumber } returns number
		every { premiereDate } returns day?.atStartOfDay()
	}

	private fun series(said: String?) = mockk<BaseItemDto> {
		every { type } returns BaseItemKind.SERIES
		every { status } returns said
	}

	@Test
	fun `only episodes that did not air yet, each once, in order`() {
		val held = listOf(episode(2, 1), episode(2, 2))
		val missing = listOf(
			episode(2, 4, today.plusDays(9)), episode(2, 3, today), episode(2, 4, today.plusDays(9)), // twice in Jellyfin
			episode(2, 2, today.plusDays(2)), // already here
			episode(2, 0, today.minusDays(3)), // should have been here: not promised any more
			episode(1, 5, today.minusDays(400)), episode(2, 5), episode(0, 1, today.plusDays(3)),
		)
		assertEquals(listOf(2 to 3, 2 to 4), ahead(missing, held, today).map { it.parentIndexNumber to it.indexNumber })
	}

	@Test
	fun `the box says over, airing now, coming or going on`() {
		val held = listOf(episode(1, 1), episode(2, 1))
		assertEquals("הסדרה הסתיימה", standing(series("Ended"), held, emptyList()))
		assertEquals("הסדרה ממשיכה", standing(series("Continuing"), held, emptyList()))
		assertEquals("עונה 2 משודרת כעת", standing(series("Continuing"), held, listOf(episode(2, 2), episode(3, 1))))
		assertEquals("עונה 3 בדרך", standing(series("Ended"), held, listOf(episode(3, 1))))
		assertEquals(null, standing(series(null), held, emptyList()))
		// Tracker on 29.12: seasons 1 and 2 are here, season 4 is on the air and only the service knows
		assertEquals("עונה 4 משודרת כעת", standing(series("Continuing"), held, emptyList(), Airs("x", "coming", "2027-01-17", 4, 10)))
		assertEquals("עונה 4 משודרת כעת", standing(series("Continuing"), held, listOf(episode(4, 10))))
		assertEquals("עונה 3 בדרך", standing(series("Continuing"), held, emptyList(), Airs("x", "coming", "2027-01-17", 3, 1)))
		assertEquals("הסדרה ממשיכה", standing(series("Continuing"), held, emptyList(), Airs("עונה 3, עוד אין תאריך", "no_date", null, 3)))
	}

	@Test
	fun `the day said is two days after it airs`() {
		assertEquals("צפוי היום", expected(today.minusDays(2), today))
		assertEquals("צפוי ב-30 בדצמבר", expected(today, today))
		assertEquals("צפוי ב-9 בינואר", expected(LocalDate.of(2027, 1, 7), today))
		assertEquals("צפוי ב-5 בדצמבר 2027", expected(LocalDate.of(2027, 12, 3), today))
		assertEquals("עונה 3, פרק 1, צפוי היום", Airs("x", "coming", LocalDate.now().minusDays(2).toString(), 3, 1).here)
		assertEquals("עונה 3, עוד אין תאריך", Airs("עונה 3, עוד אין תאריך", "no_date", null, 3).here)
	}
}
