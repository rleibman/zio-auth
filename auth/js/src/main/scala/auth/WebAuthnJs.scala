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

import japgolly.scalajs.react.AsyncCallback
import org.scalajs.dom.window

import java.util.Base64
import scala.scalajs.js
import scala.scalajs.js.typedarray.*

/** The browser's WebAuthn API (`navigator.credentials`), which scalajs-dom has no facade for. The server speaks
  * WebAuthn's JSON forms, where binary values are Base64url strings; the browser's API wants and returns ArrayBuffers.
  * This converts between them, so nothing depends on the browser having
  * `PublicKeyCredential.parseCreationOptionsFromJSON` or `toJSON`.
  */
private[auth] object WebAuthnJs {

  /** Whether this browser can make and use passkeys at all. */
  def supported: Boolean =
    !js.isUndefined(window.asInstanceOf[js.Dynamic].PublicKeyCredential) &&
      !js.isUndefined(window.navigator.asInstanceOf[js.Dynamic].credentials)

  private def toBuffer(base64Url: String): ArrayBuffer = Base64.getUrlDecoder.decode(base64Url).toTypedArray.buffer

  private def toBase64Url(buffer: js.Any): String =
    Base64.getUrlEncoder.withoutPadding.encodeToString(Int8Array(buffer.asInstanceOf[ArrayBuffer]).toArray)

  private def isPresent(value: js.Dynamic): Boolean = !js.isUndefined(value) && value != null

  /** The `id`s of a list of credential descriptors, Base64url to ArrayBuffer, in place. */
  private def decodeDescriptors(list: js.Dynamic): Unit =
    if (isPresent(list))
      list.asInstanceOf[js.Array[js.Dynamic]].foreach(d => d.id = toBuffer(d.id.asInstanceOf[String]))

  /** `navigator.credentials.create`, from the server's options (`PublicKeyCredentialCreationOptionsJSON`), answering
    * `RegistrationResponseJSON`, as a JSON string.
    */
  def create(optionsJson: String): AsyncCallback[String] =
    for {
      options <- AsyncCallback.delay {
        val o = js.JSON.parse(optionsJson)
        o.challenge = toBuffer(o.challenge.asInstanceOf[String])
        o.user.id = toBuffer(o.user.id.asInstanceOf[String])
        decodeDescriptors(o.excludeCredentials)
        o
      }
      credential <- AsyncCallback.fromJsPromise(
        window.navigator
          .asInstanceOf[js.Dynamic].credentials.create(js.Dynamic.literal(publicKey = options))
          .asInstanceOf[js.Promise[js.Dynamic]],
      )
    } yield {
      val response = credential.response
      val transports =
        if (isPresent(response.getTransports)) response.getTransports().asInstanceOf[js.Array[String]]
        else js.Array[String]()
      js.JSON.stringify(
        js.Dynamic.literal(
          id = credential.id,
          rawId = toBase64Url(credential.rawId),
          `type` = credential.`type`,
          response = js.Dynamic.literal(
            clientDataJSON = toBase64Url(response.clientDataJSON),
            attestationObject = toBase64Url(response.attestationObject),
            transports = transports,
          ),
          clientExtensionResults = js.Dynamic.literal(),
        ),
      )
    }

  /** `navigator.credentials.get`, from the server's options (`PublicKeyCredentialRequestOptionsJSON`), answering
    * `AuthenticationResponseJSON`, as a JSON string.
    */
  def get(optionsJson: String): AsyncCallback[String] =
    for {
      options <- AsyncCallback.delay {
        val o = js.JSON.parse(optionsJson)
        o.challenge = toBuffer(o.challenge.asInstanceOf[String])
        decodeDescriptors(o.allowCredentials)
        o
      }
      credential <- AsyncCallback.fromJsPromise(
        window.navigator
          .asInstanceOf[js.Dynamic].credentials.get(js.Dynamic.literal(publicKey = options))
          .asInstanceOf[js.Promise[js.Dynamic]],
      )
    } yield {
      val response = credential.response
      val answer = js.Dynamic.literal(
        clientDataJSON = toBase64Url(response.clientDataJSON),
        authenticatorData = toBase64Url(response.authenticatorData),
        signature = toBase64Url(response.signature),
      )
      // Absent unless the credential is discoverable (as passkeys are).
      if (isPresent(response.userHandle)) answer.userHandle = toBase64Url(response.userHandle)
      js.JSON.stringify(
        js.Dynamic.literal(
          id = credential.id,
          rawId = toBase64Url(credential.rawId),
          `type` = credential.`type`,
          response = answer,
          clientExtensionResults = js.Dynamic.literal(),
        ),
      )
    }

  /** What to tell the user when the browser's API failed: most often they cancelled, or took too long. */
  def describe(error: Throwable): String = {
    val name = error match {
      case js.JavaScriptException(e) if js.typeOf(e) == "object" && e != null =>
        e.asInstanceOf[js.Dynamic].name.asInstanceOf[js.UndefOr[String]].toOption
      case _ => None
    }
    name match {
      case Some("NotAllowedError")   => "The passkey request was cancelled or timed out."
      case Some("InvalidStateError") => "This device already has a passkey for your account."
      case _                         => "Your browser couldn't use a passkey just now."
    }
  }

}
