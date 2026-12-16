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

  /** Challenges in this process's memory. Expired ones are dropped whenever one is added, so nothing needs to run in
    * the background, and the store can't grow past what `lifetime` lets accumulate.
    */
  final case class InMemory(
    store:    Ref[Map[String, Entry]],
    lifetime: Duration,
  ) extends PasskeyChallengeStore {

    override def put(
      challenge: String,
      entry:     Entry,
    ): UIO[Unit] =
      Clock.instant.flatMap { now =>
        store.update(_.filter { case (_, e) => e.createdAt.plus(lifetime).isAfter(now) } + (challenge -> entry))
      }

    override def remove(challenge: String): UIO[Option[Entry]] =
      store.modify(map => (map.get(challenge), map - challenge))

  }

  def inMemory(lifetime: Duration): UIO[PasskeyChallengeStore] =
    Ref.make(Map.empty[String, Entry]).map(InMemory(_, lifetime))

}
