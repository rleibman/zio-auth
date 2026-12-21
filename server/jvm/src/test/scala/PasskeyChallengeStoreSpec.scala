/*
 * Copyright (c) 2025 Roberto Leibman
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy of
 * this software and associated documentation files (the "Software"), to deal in
 * the Software without restriction, including without limitation the rights to
 * use, copy, modify, merge, publish, distribute, sublicense, and/or sell copies of
 * the Software, and to permit persons to whom the Software is furnished to do so,
 * subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in all
 * copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY, FITNESS
 * FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE AUTHORS OR
 * COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER LIABILITY, WHETHER
 * IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM, OUT OF OR IN
 * CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE SOFTWARE.
 */

import auth.passkey.PasskeyChallengeStore
import auth.passkey.PasskeyChallengeStore.{Entry, Purpose}
import zio.*
import zio.test.*

import java.time.Instant

object PasskeyChallengeStoreSpec extends ZIOSpecDefault {

  private def entry(at: Instant): Entry = Entry(at, Purpose.SignIn, None)

  override def spec =
    suite("PasskeyChallengeStoreSpec")(
      test("a challenge works once") {
        for {
          now   <- Clock.instant
          store <- PasskeyChallengeStore.inMemory(5.minutes)
          _     <- store.put("a", entry(now))
          first <- store.remove("a")
          again <- store.remove("a")
        } yield assertTrue(first.contains(entry(now)), again.isEmpty)
      },
      test("an expired challenge is dropped when another is added") {
        for {
          now   <- Clock.instant
          store <- PasskeyChallengeStore.inMemory(5.minutes)
          _     <- store.put("old", entry(now.minusSeconds(600)))
          _     <- store.put("new", entry(now))
          old   <- store.remove("old")
          fresh <- store.remove("new")
        } yield assertTrue(old.isEmpty, fresh.isDefined)
      },
      test("a flood of ceremonies never finished keeps at most the capacity, the newest ones") {
        for {
          now   <- Clock.instant
          store <- PasskeyChallengeStore.inMemory(30.minutes, capacity = 100)
          _     <- ZIO.foreachDiscard(1 to 5000)(i => store.put(s"c$i", entry(now)))
          held <- store match {
            case m: PasskeyChallengeStore.InMemory => m.store.get.map(p => (p.entries.size, p.order.size))
            case _ => ZIO.succeed((-1, -1))
          }
          oldest <- store.remove("c1")
          newest <- store.remove("c5000")
        } yield assertTrue(held == (100, 100), oldest.isEmpty, newest.isDefined)
      },
      test("challenges taken out don't hold their place in the arrival order for long") {
        for {
          now   <- Clock.instant
          store <- PasskeyChallengeStore.inMemory(5.minutes, capacity = 100)
          _     <- ZIO.foreachDiscard(1 to 50)(i => store.put(s"c$i", entry(now)) *> store.remove(s"c$i"))
          _     <- store.put("late", entry(now.plusSeconds(1)))
          held <- store match {
            case m: PasskeyChallengeStore.InMemory => m.store.get.map(_.order.size)
            case _ => ZIO.succeed(-1)
          }
        } yield assertTrue(held == 1)
      },
    ) @@ TestAspect.withLiveClock

}
