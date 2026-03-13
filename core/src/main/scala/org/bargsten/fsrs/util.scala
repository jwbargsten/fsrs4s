package org.bargsten.fsrs

import java.time.{Instant, Duration as JDuration}
import scala.concurrent.duration.*

// import scala.util.chaining.*

private[fsrs] object util {
  def between(startInclusive: Instant, endExclusive: Instant): FiniteDuration =
    Duration(JDuration.between(startInclusive, endExclusive).toMillis, MILLISECONDS)

  // https://contributors.scala-lang.org/t/new-function-pipeif-proposal/5223/3
  extension [A](a: A) {
    def cond[B >: A](pf: PartialFunction[A, B]): B = pf.applyOrElse(a, identity)
  }

  extension (i: Instant) {
    def minus(duration: Duration): Instant = i.minus(JDuration.ofNanos(duration.toNanos))
    def plus(duration: Duration): Instant = i.plus(JDuration.ofNanos(duration.toNanos))
  }
}
