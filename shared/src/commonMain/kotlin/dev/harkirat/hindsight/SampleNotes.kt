package dev.harkirat.hindsight

import dev.harkirat.hindsight.core.Dates
import dev.harkirat.hindsight.notes.Note

/** Fictional entries offered on first launch so the app can be tried without typing. */
object SampleNotes {
    private fun note(id: String, title: String, year: Int, month: Int, day: Int, body: String): Note {
        val time = Dates.epochMillis(year, month, day)
        return Note("sample-$id", title, body.trimIndent(), time, time)
    }

    val all: List<Note> = listOf(
        note(
            "move", "Apartment decision", 2026, 9, 14,
            """
            Toured both places again today. The North Park one has the better kitchen but the commute is 40 minutes each way.

            Decided: we're taking the smaller place in Normal Heights. Rent is $2,350, it's a 12 minute bike ride to work, and the landlord allows the cat. Lease starts November 1.
            """,
        ),
        note(
            "movers", "Moving logistics", 2026, 10, 20,
            """
            Booked Coastline Movers for October 31, 8am arrival window. Quote was $640 for a two-person crew, three hours minimum.
            Still need to cancel the internet at the old place and forward mail.
            """,
        ),
        note(
            "run", "Half marathon training", 2026, 8, 3,
            """
            Week 6 of the plan. Long run was 9 miles at 9:40 pace and my left knee felt fine.
            Coach says: keep easy days truly easy, and add one hill session on Thursdays.
            Race is the Bay Trail Half on December 13.
            """,
        ),
        note(
            "book", "Book club notes: The Long Way Home", 2026, 7, 22,
            """
            Everyone liked the first half more than the ending. Priya thought the sister's letters were the best part.
            Next month we're reading a short story collection, Maya is hosting.
            """,
        ),
        note(
            "oneonone", "1:1 with Dana", 2026, 10, 2,
            """
            Talked about the promotion timeline. Dana wants to see me lead the offline sync project end to end before the spring review.
            Action items: write the design doc by October 16, and pair with Luis on the conflict-resolution part.
            """,
        ),
        note(
            "recipe", "Weeknight dal", 2026, 6, 11,
            """
            Red lentils, 1 cup, rinsed. Simmer with turmeric and salt for 20 minutes.
            Tadka: ghee, cumin seeds, garlic, dried chili. Pour over at the end and finish with lemon.
            Doubled the garlic this time, which was a good call.
            """,
        ),
        note(
            "gift", "Gift ideas", 2026, 11, 2,
            """
            Mom: the blue ceramic planter from the farmers market, or a pottery class voucher.
            Sam: new bike lights, his front one broke in October.
            """,
        ),
        note(
            "doctor", "Physio appointment", 2026, 8, 28,
            """
            Physio said the knee pain is IT band tightness, not a joint issue. Foam roll every evening and do clamshells, 3 sets of 15.
            Follow-up in four weeks if it comes back.
            """,
        ),
    )
}
