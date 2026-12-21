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

import japgolly.scalajs.react.React
import japgolly.scalajs.react.feature.Context

/** Every word zio-auth's pages and its client say to a person, so an application can show them in its own language.
  * English by default: the words zio-auth always used, so an application that passes nothing sees no change.
  *
  * Give them to [[LoginRouter]] (`texts = …`), which hands them to its pages through [[AuthTexts.context]]; wrap
  * [[AddPasskey]] in `AuthTexts.context.provide(texts)(…)`; the [[AuthClient]] calls take them as their last argument.
  * Where a sentence holds a value (an address, a server's message), the field is a function from it.
  *
  * @param language
  *   the language these are in (e.g. `es`), sent with a registration and a password-recovery request so the server can
  *   write its email in it; none: the server decides
  */
final case class AuthTexts(
  language: Option[String] = None,
  // The sign-in page
  signInHeading:     String = "Sign in to your account",
  signInIntro:       String = "Welcome back! Please enter your details to login.",
  signInWithPasskey: String = "Sign in with a passkey",
  or:                String = "OR",
  emailAddress:      String = "Email Address",
  emailPlaceholder:  String = "wizard@example.com",
  password:          String = "Password",
  forgotPassword:    String = "Forgot password?",
  login:             String = "Login",
  noAccount:         String = "Don't have an account?",
  registerNow:       String = "Register now",
  agreeToTerms:      String = "By Logging in you agree to our terms of service and privacy policy.",
  // Asking for a password reset, and choosing the new password
  resetHeading:  String = "Reset Your Password",
  resetIntro:    String = "Enter your email to receive a password reset link.",
  resetLinkSent: String = "Reset link sent",
  checkEmailForReset: String => String = email =>
    s"Please check your email $email for instructions to reset your password. Make sure you check your SPAM folder!!!",
  requestReset:         String = "Request Password Reset",
  rememberedPassword:   String = "Remembered your password?",
  signIn:               String = "Sign In",
  newPasswordIntro:     String = "Enter your new password.",
  errorSettingPassword: String => String = error => s"Error setting password: $error",
  repeatPassword:       String = "Repeat Password",
  resetPassword:        String = "Reset Password",
  // Registering, and confirming the registration
  createHeading:               String = "Create your account",
  createIntro:                 String = "Join the ranks of adventurers in the realm.",
  errorRequestingRegistration: String => String = error => s"Error requesting registration: $error",
  accountCreated: String =
    "Account created successfully, please await for an email to confirm registration. Make sure you check your SPAM folder!!!",
  creationSubmitted: String = "Account Creation Submitted",
  checkEmailForConfirmation: String => String = email =>
    s"Please check your email $email for instructions to validate your account creation. Make sure you check your SPAM folder!!!",
  name:              String = "Name",
  namePlaceholder:   String = "MightyDM",
  email:             String = "Email",
  register:          String = "Register",
  haveAccount:       String = "Already have an account?",
  activationHeading: String = "Account Activation",
  activated:         String = "Account Activated",
  readyTo:           String = "You're ready to ",
  logIn:             String = "Log in.",
  creationFailed:    String = "Account Creation Failed",
  // Adding a passkey
  cantMakePasskeys:       String = "This browser can't make passkeys.",
  passkeyAdded:           String => String = name => s"Passkey \"$name\" added.",
  passkeyName:            String = "Passkey name",
  passkeyNamePlaceholder: String = "e.g. My laptop",
  addPasskey:             String = "Add a passkey",
  // What the client says when a call fails
  noToken:                   String = "No token received",
  serverCouldntSignIn:       String = "The server couldn't sign you in just now. Please try again in a moment.",
  unexpectedAnswer:          Int => String = code => s"Unexpected answer from the server ($code).",
  invalidCredentials:        String = "Invalid email or password, sorry, try again.",
  passkeysUnavailable:       String = "Passkeys aren't available here.",
  couldntBeginPasskeySignIn: String = "The server couldn't begin a passkey sign-in.",
  passkeyCouldntSignIn:      String = "That passkey couldn't sign you in.",
  couldntBeginAddingPasskey: String = "The server couldn't begin adding a passkey.",
  passkeyNotAdded:           String = "The passkey wasn't added.",
  passkeyCancelled:          String = "The passkey request was cancelled or timed out.",
  passkeyAlreadyOnDevice:    String = "This device already has a passkey for your account.",
  passkeyFailed:             String = "Your browser couldn't use a passkey just now.",
  // The checks a registration or a new password goes through, in the browser
  validation: AuthValidationTexts = AuthValidationTexts.english,
)

object AuthTexts {

  /** English: the words zio-auth always used. */
  val english: AuthTexts = AuthTexts()

  /** The words zio-auth's pages read; [[LoginRouter]] provides the ones it was given. English outside it. */
  val context: Context[AuthTexts] = React.createContext(english)

}
