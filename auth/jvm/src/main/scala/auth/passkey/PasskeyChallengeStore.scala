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

package auth.passkey

import zio.*

import java.time.Instant

/** Where passkey challenges wait between a ceremony's begin and its finish. A challenge works once: [[remove]] takes it
  * out. The default ([[PasskeyChallengeStore.inMemory]]) lives in one process; an application running several servers
  * behind a load balancer needs one they share.
  */
trait PasskeyChallengeStore {

  def put(
    challenge: String,
    entry:     PasskeyChallengeStore.Entry,
  ): UIO[Unit]

  /** Takes the challenge's entry out (a challenge works once). */
  def remove(challenge: String): UIO[Option[PasskeyChallengeStore.Entry]]

}

object PasskeyChallengeStore {

  enum Purpose {

    /** Adding a passkey to the signed-in user (whose key is kept, JSON-encoded, in `user`). */
    case Registration

    /** Signing in with a passkey. */
    case SignIn

  }

  /** A pending ceremony: when it started, what for, and (for a registration) the user's key, JSON-encoded. */
  final case class Entry(
    createdAt: Instant,
    purpose:   Purpose,
    user:      Option[String],
  )

  /** The challenges waiting, and the order they came in (oldest first), so expired ones are dropped from the front. */
  final case class Pending(
    entries: Map[String, Entry],
    order:   scala.collection.immutable.Queue[(String, Instant)],
  )

  /** Challenges in this process's memory. Expired ones are dropped from the front of the arrival order whenever one is
    * added, in amortised constant time, so nothing needs to run in the background. At most `capacity` wait at once:
    * past it the oldest goes, so a flood of ceremonies begun and never finished can't grow the heap without bound (it
    * can only push out older pending ceremonies, which their browsers then begin again).
    */
  final case class InMemory(
    store:    Ref[Pending],
    lifetime: Duration,
    capacity: Int,
  ) extends PasskeyChallengeStore {

    override def put(
      challenge: String,
      entry:     Entry,
    ): UIO[Unit] =
      Clock.instant.flatMap { now =>
        store.update { pending =>
          val added =
            Pending(pending.entries + (challenge -> entry), pending.order.enqueue(challenge -> entry.createdAt))
          InMemory.trimmed(added, now, lifetime, capacity)
        }
      }

    override def remove(challenge: String): UIO[Option[Entry]] =
      store.modify(p => (p.entries.get(challenge), p.copy(entries = p.entries - challenge)))

  }

  object InMemory {

    /** Drops, from the front, what has expired, what was already taken out, and what is past `capacity`. */
    @scala.annotation.tailrec
    def trimmed(
      pending:  Pending,
      now:      Instant,
      lifetime: Duration,
      capacity: Int,
    ): Pending =
      pending.order.dequeueOption match {
        case Some(((challenge, createdAt), rest)) =>
          val gone = !pending.entries.get(challenge).exists(_.createdAt == createdAt)
          val expired = !createdAt.plus(lifetime).isAfter(now)
          if (gone) trimmed(pending.copy(order = rest), now, lifetime, capacity)
          else if (expired || pending.entries.size > capacity)
            trimmed(Pending(pending.entries - challenge, rest), now, lifetime, capacity)
          else pending
        case None => pending
      }

  }

  /** The most challenges [[inMemory]] keeps waiting at once, by default. */
  val defaultCapacity: Int = 10000

  def inMemory(
    lifetime: Duration,
    capacity: Int = defaultCapacity,
  ): UIO[PasskeyChallengeStore] =
    Ref
      .make(Pending(Map.empty, scala.collection.immutable.Queue.empty))
      .map(InMemory(_, lifetime, capacity))

}
