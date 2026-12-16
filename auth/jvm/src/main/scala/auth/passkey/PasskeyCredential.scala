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

import zio.Chunk

import java.time.Instant

/** A passkey registered to a user, as the application stores it (see the passkey hooks of [[auth.AuthServer]]).
  *
  * @param credentialId
  *   the credential's id, Base64url without padding: the key to look it up by when it signs in. Unique.
  * @param userPK
  *   the user it belongs to
  * @param publicKey
  *   the credential's public key, a COSE_Key (CBOR) as the authenticator gave it. Not secret, but must not change.
  * @param signatureCount
  *   the authenticator's signature counter at its last use: a counter that fails to go up marks a cloned authenticator,
  *   and the sign-in is refused. Authenticators that don't count keep it at 0.
  * @param transports
  *   how the browser can reach the authenticator (`internal`, `usb`, `hybrid`...), as the browser reported them
  * @param name
  *   a name the user chose, to tell their passkeys apart
  */
final case class PasskeyCredential[UserPK](
  credentialId:   String,
  userPK:         UserPK,
  publicKey:      Chunk[Byte],
  signatureCount: Long,
  transports:     Set[String],
  name:           String,
  createdAt:      Instant,
  lastUsedAt:     Option[Instant],
)
