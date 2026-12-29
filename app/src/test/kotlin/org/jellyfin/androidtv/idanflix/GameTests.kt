package org.jellyfin.androidtv.idanflix

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import org.jellyfin.androidtv.idanflix.data.Card
import org.jellyfin.androidtv.idanflix.data.Game
import org.jellyfin.androidtv.idanflix.data.GameStep
import org.jellyfin.androidtv.idanflix.data.GameStep.How
import org.jellyfin.androidtv.idanflix.data.Extras
import org.jellyfin.androidtv.idanflix.data.ServiceClient

private fun titles(count: Int) = (0 until count).map { Card(id = "t$it", name = "t$it") }

private fun Game.play(vararg picks: Int?) = picks.forEach {
	if (step is GameStep.Pass) ready()
	choose(it)
}

private val Game.end get() = step.shouldBeInstanceOf<GameStep.End>()

class GameTests : FunSpec({
	test("the remote goes round, and the next player sees the same pairs") {
		val game = Game(players = 2, titles(10))
		val first = game.step.shouldBeInstanceOf<GameStep.Pick>()
		first.rounds shouldBe 5
		first.pair.map { it.id } shouldContainExactly listOf("t0", "t1")
		game.play(0, 0, 0, 0, 0)
		game.step shouldBe GameStep.Pass(0, 1)
		game.ready()
		val second = game.step.shouldBeInstanceOf<GameStep.Pick>()
		second.player shouldBe 1
		second.round shouldBe 0
		second.pair shouldContainExactly first.pair
	}

	test("a title both picked, and up to two that came close") {
		val game = Game(2, titles(10))
		game.play(0, 0, 0, 1, null)
		game.play(1, 0, 1, 1, 0)
		// both: t2 and t7; one of the two: t0, t4
		game.end.how shouldBe How.ALL
		game.end.card?.id shouldBe "t2"
		game.end.near.map { it.id } shouldContainExactly listOf("t7", "t0")
	}

	test("no match: a last round between the favourites, and then a draw") {
		val game = Game(2, titles(4), draw = { 1 })
		game.play(0, 0)
		game.play(1, 1)
		val last = game.step.shouldBeInstanceOf<GameStep.Pass>()
		last.to shouldBe 0
		game.ready()
		game.step.shouldBeInstanceOf<GameStep.Pick>().let {
			it.last shouldBe true
			it.pair.map { card -> card.id } shouldContainExactly listOf("t0", "t1")
		}
		game.play(0, 1)
		game.end.how shouldBe How.DRAWN
		game.end.card?.id shouldBe "t1"
		game.end.near.first().id shouldBe "t0"
	}

	test("the last round can agree") {
		val game = Game(2, titles(4))
		game.play(0, 0)
		game.play(1, 1)
		game.play(1, 1)
		game.end.how shouldBe How.ALL
		game.end.card?.id shouldBe "t1"
	}

	test("one who picked nothing leaves the other's favourite, and two such leave nothing") {
		val one = Game(2, titles(4))
		one.play(null, 1)
		one.play(null, null)
		one.end.how shouldBe How.SOME
		one.end.card?.id shouldBe "t3"
		val none = Game(2, titles(4))
		none.play(null, null)
		none.play(null, null)
		none.end.how shouldBe How.NONE
		none.end.card shouldBe null
	}

	test("three players: what two of them picked goes to the last round") {
		val game = Game(3, titles(6))
		game.play(0, null, 0)
		game.play(1, null, 0)
		game.play(null, 1, null)
		game.play(0)
		game.step shouldBe GameStep.Pass(0, 1)
		game.ready()
		game.step.shouldBeInstanceOf<GameStep.Pick>().pair.map { it.id } shouldContainExactly listOf("t4", "t0")
	}

	test("five rounds at most, and no half round") {
		Game(2, titles(13)).step.shouldBeInstanceOf<GameStep.Pick>().rounds shouldBe 5
		Game(2, titles(5)).step.shouldBeInstanceOf<GameStep.Pick>().rounds shouldBe 2
	}

	test("the titles of a game, with the time there is and what was offered before") {
		val service = FakeService()
		val extras = Extras(ServiceClient { service.address })
		service.answer = 200 to """{"items":[{"id":"a","type":"series","name":"A","minutes":50,"seasons":1,"episodes":6,"line":"l"}]}"""
		extras.game("t", series = true, minutes = 65, skip = listOf("x", "y"))?.items?.single()?.episodes shouldBe 6
		service.asked.last() shouldBe "GET /idanflix/api/app/game/series "
		service.query shouldBe "minutes=65&skip=x,y"
		extras.game("t", series = false, minutes = null, skip = emptyList())
		service.asked.last() shouldBe "GET /idanflix/api/app/game/movies "
		service.query shouldBe null
		service.answer = 200 to """{"items":[],"fit":1}"""
		extras.game("t", series = false, minutes = 95, skip = emptyList())?.fit shouldBe 1
		service.stop()
	}
})
