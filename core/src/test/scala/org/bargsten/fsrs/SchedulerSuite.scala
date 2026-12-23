package org.bargsten.fsrs

import org.scalatest.funsuite.AnyFunSuite
import org.bargsten.fsrs.Rating.Easy
import org.bargsten.fsrs.{Card, Parameters, Rating, Review, Scheduler, State}

import org.bargsten.fsrs.util.*

import java.time.{Clock, Instant, ZoneOffset}
import scala.concurrent.duration.*
import scala.util.Random

class SchedulerSuite extends AnyFunSuite {
  val now = Instant.parse("2024-01-01T12:00:00Z")
  given Clock = Clock.fixed(now, ZoneOffset.UTC)
  val params = Parameters(withFuzzing = false)
  val scheduler = new Scheduler(params)

  test("new card with Good rating initializes stability and difficulty") {
    val card = Card()
    val review = Review(Rating.Good, now)
    val (updated, _) = scheduler.review(card, review)

    assert(updated.stability > 0)
    assert(updated.difficulty > 0)
    assert(updated.lastReview.contains(now))
    assert(updated.firstReview.contains(now))
    assert(updated.state == State.Learning)
    assert(updated.step == 1)
  }

  test("new card with Easy rating transitions to Review") {
    val card = Card()
    val review = Review(Easy, now)
    val (updated, _) = scheduler.review(card, review)

    assert(updated.state == State.Review)
    assert(updated.step == 0)
    assert(updated.due.isAfter(now))
  }

  test("learning card progresses through steps with Good") {
    val card = Card()
    val (c1, _) = scheduler.review(card, Review(Rating.Good, now))
    assert(c1.state == State.Learning)
    assert(c1.step == 1)

    val (c2, _) = scheduler.review(c1, Review(Rating.Good, now.plus(10.minutes)))
    assert(c2.state == State.Review)
  }

  test("learning card resets step on Again") {
    val card = Card()
    val (c1, _) = scheduler.review(card, Review(Rating.Good, now))
    assert(c1.step == 1)

    val (c2, _) = scheduler.review(c1, Review(Rating.Again, now.plus(10.minutes)))
    assert(c2.step == 0)
    assert(c2.state == State.Learning)
  }

  test("review card transitions to Relearning on Again") {
    val reviewCard = Card(
      state = State.Review,
      stability = 10.0,
      difficulty = 5.0,
      lastReview = Some(now.minus(10.days))
    )
    val (updated, _) = scheduler.review(reviewCard, Review(Rating.Again, now))

    assert(updated.state == State.Relearning)
    assert(updated.step == 0)
  }

  test("review card stays in Review on Good") {
    val reviewCard = Card(
      state = State.Review,
      stability = 10.0,
      difficulty = 5.0,
      lastReview = Some(now.minus(10.days))
    )
    val review = Review(Rating.Good, now)
    val (updated, _) = scheduler.review(reviewCard, review)

    assert(updated.state == State.Review)
    assert(updated.stability > reviewCard.stability)
  }

  test("relearning card transitions to Review on Good at last step") {
    val relearningCard = Card(
      state = State.Relearning,
      stability = 5.0,
      difficulty = 5.0,
      step = 0,
      lastReview = Some(now.minus(10.minutes))
    )
    val review = Review(Rating.Good, now)
    val (updated, _) = scheduler.review(relearningCard, review)

    assert(updated.state == State.Review)
  }

  test("stability increases on successful review") {
    val reviewCard = Card(
      state = State.Review,
      stability = 10.0,
      difficulty = 5.0,
      lastReview = Some(now.minus(10.days))
    )
    val review = Review(Rating.Good, now)
    val (updated, _) = scheduler.review(reviewCard, review)
    assert(updated.stability > reviewCard.stability)
  }

  test("difficulty decreases on Easy rating") {
    val reviewCard = Card(
      state = State.Review,
      stability = 10.0,
      difficulty = 5.0,
      lastReview = Some(now.minus(10.days))
    )
    val review = Review(Rating.Easy, now)
    val (updated, _) = scheduler.review(reviewCard, review)
    assert(updated.difficulty < reviewCard.difficulty)
  }

  test("difficulty increases on Again rating") {
    val reviewCard = Card(
      state = State.Review,
      stability = 10.0,
      difficulty = 5.0,
      lastReview = Some(now.minus(10.days))
    )
    val review = Review(Rating.Again, now)
    val (updated, _) = scheduler.review(reviewCard, review)
    assert(updated.difficulty > reviewCard.difficulty)
  }

  test("review log entry is created correctly") {
    val card = Card()
    val duration = Some(5.seconds)
    val review = Review(Rating.Good, now, duration)
    val (_, logEntry) = scheduler.review(card, review)

    assert(logEntry.cardId == card.id)
    assert(logEntry.rating == Rating.Good)
    assert(logEntry.reviewedAt == now)
    assert(logEntry.duration == duration)
  }

  test("empty learning steps transitions directly to Review") {
    val paramsNoSteps = Parameters(learningSteps = List.empty, withFuzzing = false)
    val schedulerNoSteps = new Scheduler(paramsNoSteps)
    val card = Card()

    val review = Review(Rating.Good, now)
    val (updated, _) = schedulerNoSteps.review(card, review)
    assert(updated.state == State.Review)
  }

  test("retrievability of new card is 0") {
    val card = Card()
    assert(scheduler.calcRetrievability(card) == 0.0)
  }

  test("retrievability with zero stability returns 0") {
    val card = Card(lastReview = Some(now.minus(5.days)), stability = 0.0)
    assert(scheduler.calcRetrievability(card, now) == 0.0)
  }

  test("interval history matches Python reference") {
    val testRatings = List(
      Rating.Good,
      Rating.Good,
      Rating.Good,
      Rating.Good,
      Rating.Good,
      Rating.Good,
      Rating.Again,
      Rating.Again,
      Rating.Good,
      Rating.Good,
      Rating.Good,
      Rating.Good,
      Rating.Good
    )
    val pythonParams = Parameters(withFuzzing = false)
    val pythonScheduler = new Scheduler(pythonParams)

    var card = Card()
    var reviewTime = Instant.parse("2022-11-29T12:30:00Z")
    val intervals = scala.collection.mutable.ListBuffer[Long]()

    for (rating <- testRatings) {
      val review = Review(rating, reviewTime)
      val (updated, _) = pythonScheduler.review(card, review)
      val intervalDays = between(updated.lastReview.get, updated.due).toDays
      intervals += intervalDays
      reviewTime = updated.due
      card = updated
    }

    assert(intervals.toList == List(0L, 2L, 11L, 46L, 163L, 498L, 0L, 0L, 2L, 4L, 7L, 12L, 21L))
  }

  test("stability and difficulty match Python after review sequence") {
    val ratings = List(Rating.Again, Rating.Good, Rating.Good, Rating.Good, Rating.Good, Rating.Good)
    val ivlHistory = List(0, 0, 1, 3, 8, 21)

    val pythonParams = Parameters(withFuzzing = false)
    val pythonScheduler = new Scheduler(pythonParams)

    var card = Card()
    var reviewTime = Instant.parse("2022-11-29T12:30:00Z")

    for ((rating, ivl) <- ratings.zip(ivlHistory)) {
      reviewTime = reviewTime.plus(ivl.days)
      val review = Review(rating, reviewTime)
      val (updated, _) = pythonScheduler.review(card, review)
      card = updated
    }

    assert(math.abs(card.stability - 53.62691) < 1e-4)
    assert(math.abs(card.difficulty - 6.3574867) < 1e-4)
  }

  test("invalid weights count throws") {
    val tooFew = Parameters.defaultWeights.take(10)
    assertThrows[IllegalArgumentException] {
      new Scheduler(Parameters(weights = tooFew))
    }
  }

  test("out-of-bounds weight throws") {
    val badWeights = Parameters.defaultWeights.updated(0, -1.0)
    assertThrows[IllegalArgumentException] {
      new Scheduler(Parameters(weights = badWeights))
    }
  }

  test("weights at bounds accepted") {
    val atLower = Parameters.lowerBounds
    val atUpper = Parameters.upperBounds
    new Scheduler(Parameters(weights = atLower, withFuzzing = false))
    new Scheduler(Parameters(weights = atUpper, withFuzzing = false))
  }

  private def intervalDays(card: Card): Long = between(card.lastReview.get, card.due).toDays

  test("same-day Hard does not decrease stability") {
    val noSteps = Scheduler(params.copy(learningSteps = List.empty))
    val (c1, _) = noSteps.review(Card(), Review(Rating.Good, now))
    val (c2, _) = noSteps.review(c1, Review(Rating.Hard, now.plus(1.minute)))
    assert(c2.stability == c1.stability)
  }

  test("fuzzed intervals cover exactly the fuzz range") {
    val rng = new Random(42)
    for ((interval, min, max) <- List((3, 2, 4), (10, 8, 12), (30, 27, 33), (100, 93, 107))) {
      val weights = Parameters.defaultWeights.updated(3, interval.toDouble)
      val fuzzing = Scheduler(Parameters(weights = weights), rng)
      val days = List.fill(2000)(intervalDays(fuzzing.review(Card(), Review(Rating.Easy, now))._1)).toSet
      assert(days == (min.toLong to max.toLong).toSet)
    }
  }

  test("review by rating uses the given clock") {
    val (updated, log) = scheduler.review(Card(), Rating.Good)
    assert(updated.lastReview.contains(now))
    assert(log.reviewedAt == now)
  }

  test("learning card without stability is initialized despite lastReview") {
    val (fresh, _) = scheduler.review(Card(), Review(Rating.Good, now))
    for (last <- List(now.minus(1.minute), now.minus(10.days))) {
      val (updated, _) = scheduler.review(Card(lastReview = Some(last)), Review(Rating.Good, now))
      assert(updated.stability == fresh.stability)
      assert(updated.difficulty == fresh.difficulty)
    }
  }

  test("review and relearning cards without stability or difficulty are rejected") {
    for {
      state <- List(State.Review, State.Relearning)
      card <- List(
        Card(state = state),
        Card(state = state, stability = 5.0),
        Card(state = state, difficulty = 5.0)
      )
    } assertThrows[IllegalArgumentException](scheduler.review(card, Review(Rating.Good, now)))
  }

  test("learning card keeps its stability without lastReview") {
    val (updated, _) = scheduler.review(Card(stability = 50.0, difficulty = 5.0), Review(Rating.Good, now))
    assert(updated.stability > 50.0)
  }

  test("low retention is capped at the maximum interval") {
    val card =
      Card(state = State.Review, stability = 1000.0, difficulty = 5.0, lastReview = Some(now.minus(10.days)))
    val (updated, _) = Scheduler(params.copy(desiredRetention = 0.1)).review(card, Review(Rating.Good, now))
    assert(intervalDays(updated) == 36500)
  }

  test("interval ties round to even like Python") {
    for ((stability, expected) <- List((2.5, 2), (3.5, 4))) {
      val weights = Parameters.defaultWeights.updated(3, stability)
      val (updated, _) = Scheduler(params.copy(weights = weights)).review(Card(), Review(Rating.Easy, now))
      assert(intervalDays(updated) == expected)
    }
  }

  test("invalid parameters are rejected") {
    for (retention <- List(0.0, -0.1, 1.1, Double.NaN))
      assertThrows[IllegalArgumentException](Parameters(desiredRetention = retention))
    for (days <- List(0, -1, 106752))
      assertThrows[IllegalArgumentException](Parameters(maximumInterval = Days(days)))
    val error = intercept[IllegalArgumentException] {
      Parameters(weights = Parameters.defaultWeights.updated(8, Double.NaN))
    }
    assert(error.getMessage.contains("weights(8) = NaN"))
  }

  test("largest maximum interval is schedulable") {
    val card =
      Card(state = State.Review, stability = 1e6, difficulty = 5.0, lastReview = Some(now.minus(10.days)))
    val longest = Scheduler(Parameters(maximumInterval = Days(106751)))
    assert(intervalDays(longest.review(card, Review(Rating.Good, now))._1) <= 106751)
  }
}
