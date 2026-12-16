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

/** Whether the authenticator must verify the user (a PIN, a fingerprint, a face) and not only their presence (a touch).
  */
enum UserVerification(val value: String) {

  case Required extends UserVerification("required")

  case Preferred extends UserVerification("preferred")

  case Discouraged extends UserVerification("discouraged")

}

/** Passkeys (WebAuthn) for this application: set [[auth.AuthConfig.passkeys]] to turn them on.
  *
  * @param rpId
  *   the relying party id: the site's registrable domain (e.g. `example.com`), or a host under it. A passkey works only
  *   for the rpId it was made for, so changing it strands every passkey already registered.
  * @param rpName
  *   the name the browser shows when it asks the user to make or use a passkey
  * @param origins
  *   the exact origins pages may sign in from, scheme and port included (e.g. `https://example.com`); a response from
  *   any other is refused
  * @param userVerification
  *   [[UserVerification.Required]] by default: a passkey then stands in for a password and a second factor at once
  * @param timeout
  *   how long the browser waits for the user, and how long a challenge stays valid
  */
final case class PasskeyConfig(
  rpId:             String,
  rpName:           String,
  origins:          Set[String],
  userVerification: UserVerification = UserVerification.Required,
  timeout:          Duration = 5.minutes,
)
