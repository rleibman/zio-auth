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

import auth.passkey.PasskeyConfig
import zio.*

case class AuthConfig(
  secretKey: SecretKey,

  // URLs
  requestPasswordRecoveryUrl: String = "requestPasswordRecovery",
  passwordRecoveryUrl:        String = "passwordRecovery",
  requestRegistrationUrl:     String = "requestRegistration",
  confirmRegistrationUrl:     String = "confirmRegistration",
  loginUrl:                   String = "login",
  logoutUrl:                  String = "logout",
  refreshUrl:                 String = "/refresh",
  whoAmIUrl:                  String = "api/whoami",
  // Passkeys: sign-in is open, adding a passkey needs a session (so its routes go with authRoutes).
  passkeyLoginBeginUrl:     String = "passkey/login/begin",
  passkeyLoginFinishUrl:    String = "passkey/login/finish",
  passkeyRegisterBeginUrl:  String = "api/passkey/register/begin",
  passkeyRegisterFinishUrl: String = "api/passkey/register/finish",
  passkeysUrl: String = "api/passkeys", // GET lists the user's passkeys, DELETE passkeysUrl/{id} removes one

  // Stuff used for cookie
  refreshTokenName: String = "X-Refresh-Token",
  //                       sessionDomain: Option[String] = None,
  //                       sessionPath: Option[Path] = None,
  //                       sessionIsSecure: Boolean = true,
  //                       sessionIsHttpOnly: Boolean = true,
  //                       sessionSameSite: Option[SameSite] = Some(SameSite.Strict),
  accessTTL:           Duration = 1.minutes, // For testing
  refreshTTL:          Duration = 5.minutes,
  codeExpirationHours: Duration = 2.days,
  secureCookie:        Boolean = true,
  // The cookie that binds an OAuth sign-in to the browser that started it (login CSRF).
  oauthStateCookieName: String = "oauth_state",
  // Whether registering a taken address says so (409). Off by default: the answer is the same as for a new address, and the address's owner is
  // emailed instead, so registration can't be used to find out who has an account.
  revealExistingEmailOnRegistration: Boolean = false,
  // Passkeys (WebAuthn) sign-in: off unless configured. The AuthServer must also implement the passkey hooks.
  passkeys: Option[PasskeyConfig] = None,
  // The cookie that binds a passkey sign-in to the browser that began it (login CSRF).
  passkeyChallengeCookieName: String = "passkey_challenge",
)
