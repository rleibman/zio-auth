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

package auth

import zio.json.*
import zio.json.ast.Json

/** The body of a passkey registration's finish: the browser's `PublicKeyCredential` (WebAuthn's
  * `RegistrationResponseJSON`) and the name the user gave the passkey.
  */
final case class PasskeyRegistrationRequest(
  name:       String,
  credential: Json,
)

object PasskeyRegistrationRequest {

  given JsonCodec[PasskeyRegistrationRequest] = JsonCodec.derived

}

/** One of the signed-in user's passkeys, as their settings page lists it. Times are epoch milliseconds.
  *
  * @param id
  *   the credential id (Base64url), to remove it by
  */
final case class PasskeyInfo(
  id:         String,
  name:       String,
  createdAt:  Long,
  lastUsedAt: Option[Long],
  transports: List[String],
)

object PasskeyInfo {

  given JsonCodec[PasskeyInfo] = JsonCodec.derived

}
