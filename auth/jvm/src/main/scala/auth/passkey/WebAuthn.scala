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

import auth.PasskeyRefused
import com.webauthn4j.WebAuthnManager
import com.webauthn4j.converter.util.ObjectConverter
import com.webauthn4j.credential.CredentialRecordImpl
import com.webauthn4j.data.*
import com.webauthn4j.data.attestation.authenticator.{AAGUID, AttestedCredentialData, COSEKey}
import com.webauthn4j.data.attestation.statement.{COSEAlgorithmIdentifier, NoneAttestationStatement}
import com.webauthn4j.data.client.Origin
import com.webauthn4j.data.client.challenge.DefaultChallenge
import com.webauthn4j.server.ServerProperty
import zio.*
import zio.json.ast.Json

import java.nio.charset.StandardCharsets.UTF_8
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import scala.jdk.CollectionConverters.*

/** The WebAuthn ceremonies, over webauthn4j: the options a browser needs to make or use a passkey, and the verification
  * of what it sends back. Every check (signature, challenge, origin, relying party, flags, counter) is webauthn4j's;
  * nothing here decides whether a response is genuine.
  *
  * Binary values travel as Base64url without padding, as in WebAuthn's own JSON forms.
  */
object WebAuthn {

  private val objectConverter = ObjectConverter()

  // "Non-strict": no attestation trust chain is required. Passkeys are asked for with attestation "none", so there is
  // none to check; what makes a passkey trustworthy is that its key signs the challenge.
  private val manager = WebAuthnManager.createNonStrictWebAuthnManager(objectConverter)

  private val random = SecureRandom()

  private val encoder = Base64.getUrlEncoder.nn.withoutPadding.nn

  /** The signature algorithms accepted, most preferred first: ES256, EdDSA, RS256 (RS256 for Windows Hello). */
  val algorithms: List[COSEAlgorithmIdentifier] =
    List(COSEAlgorithmIdentifier.ES256, COSEAlgorithmIdentifier.EdDSA, COSEAlgorithmIdentifier.RS256)

  private val pubKeyCredParams: java.util.List[PublicKeyCredentialParameters] =
    algorithms.map(PublicKeyCredentialParameters(PublicKeyCredentialType.PUBLIC_KEY, _)).asJava

  def encode(bytes: Array[Byte]): String = encoder.encodeToString(bytes).nn

  def decode(text: String): Option[Array[Byte]] = scala.util.Try(Base64.getUrlDecoder.nn.decode(text).nn).toOption

  /** A new challenge: 32 random bytes from the platform CSPRNG, Base64url. */
  def newChallenge: UIO[String] =
    ZIO.succeed {
      val bytes = new Array[Byte](32)
      random.nextBytes(bytes)
      encode(bytes)
    }

  /** The WebAuthn user handle for a user: an HMAC of their key under the application's secret. Stable (so registering
    * twice on one authenticator replaces the passkey instead of adding another), and opaque: it names no one, and the
    * user's key can't be read from it.
    */
  def userHandle(
    secret:      String,
    userKeyJson: String,
  ): Array[Byte] = {
    val mac = Mac.getInstance("HmacSHA256").nn
    mac.init(SecretKeySpec(secret.getBytes(UTF_8), "HmacSHA256"))
    mac.doFinal(s"zio-auth passkey user handle:$userKeyJson".getBytes(UTF_8)).nn
  }

  private def descriptor(credential: PasskeyCredential[?]): Json =
    Json.Obj(
      "type"       -> Json.Str("public-key"),
      "id"         -> Json.Str(credential.credentialId),
      "transports" -> Json.Arr(Chunk.fromIterable(credential.transports.toList.sorted.map(Json.Str(_)))),
    )

  /** The options for `navigator.credentials.create` (WebAuthn's `PublicKeyCredentialCreationOptionsJSON`): a
    * discoverable credential, so signing in needs no user name, and no attestation.
    */
  def creationOptions(
    config:      PasskeyConfig,
    challenge:   String,
    userHandle:  Array[Byte],
    userName:    String,
    displayName: String,
    existing:    List[PasskeyCredential[?]],
  ): Json =
    Json.Obj(
      "rp" -> Json.Obj("id" -> Json.Str(config.rpId), "name" -> Json.Str(config.rpName)),
      "user" -> Json.Obj(
        "id"          -> Json.Str(encode(userHandle)),
        "name"        -> Json.Str(userName),
        "displayName" -> Json.Str(displayName),
      ),
      "challenge" -> Json.Str(challenge),
      "pubKeyCredParams" -> Json.Arr(
        Chunk.fromIterable(
          algorithms.map(a => Json.Obj("type" -> Json.Str("public-key"), "alg" -> Json.Num(a.getValue))),
        ),
      ),
      "timeout" -> Json.Num(config.timeout.toMillis),
      // The user's passkeys already on this authenticator: the browser says so instead of making a second.
      "excludeCredentials" -> Json.Arr(Chunk.fromIterable(existing.map(descriptor))),
      "authenticatorSelection" -> Json.Obj(
        "residentKey"        -> Json.Str("required"),
        "requireResidentKey" -> Json.Bool(true),
        "userVerification"   -> Json.Str(config.userVerification.value),
      ),
      "attestation" -> Json.Str("none"),
    )

  /** The options for `navigator.credentials.get` (WebAuthn's `PublicKeyCredentialRequestOptionsJSON`). No
    * `allowCredentials`: the user picks one of their passkeys for this site, and it says whose it is.
    */
  def requestOptions(
    config:    PasskeyConfig,
    challenge: String,
  ): Json =
    Json.Obj(
      "challenge"        -> Json.Str(challenge),
      "timeout"          -> Json.Num(config.timeout.toMillis),
      "rpId"             -> Json.Str(config.rpId),
      "userVerification" -> Json.Str(config.userVerification.value),
      "allowCredentials" -> Json.Arr(),
    )

  /** Runs a webauthn4j call; whatever it throws is a refusal, named by its kind only (the message can quote the
    * response).
    */
  private def attempt[A](what: String)(f: => A): IO[PasskeyRefused, A] =
    ZIO.attempt(f).mapError(e => PasskeyRefused(s"$what: ${e.getClass.getSimpleName}"))

  private def serverProperty(
    config:    PasskeyConfig,
    challenge: String,
  ): IO[PasskeyRefused, ServerProperty] =
    for {
      bytes   <- ZIO.fromOption(decode(challenge)).orElseFail(PasskeyRefused("Malformed challenge"))
      origins <- attempt("Bad origin in configuration")(config.origins.map(Origin(_)).asJava)
    } yield ServerProperty
      .builder().nn.origins(origins).nn.rpId(config.rpId).nn.challenge(DefaultChallenge(bytes)).nn.build().nn

  /** A registration response (WebAuthn's `RegistrationResponseJSON`), read but not yet verified. */
  def parseRegistration(json: String): IO[PasskeyRefused, RegistrationData] =
    attempt("Unreadable registration")(manager.parseRegistrationResponseJSON(json).nn)

  /** An authentication response (WebAuthn's `AuthenticationResponseJSON`), read but not yet verified. */
  def parseAuthentication(json: String): IO[PasskeyRefused, AuthenticationData] =
    attempt("Unreadable sign-in")(manager.parseAuthenticationResponseJSON(json).nn)

  /** The challenge a response answers, as the browser recorded it. Only a key to find the pending ceremony by: the
    * verification checks it again, under the authenticator's signature.
    */
  def challengeOf(registration: RegistrationData): IO[PasskeyRefused, String] =
    attempt("No challenge")(encode(registration.getCollectedClientData.nn.getChallenge.nn.getValue.nn))

  def challengeOf(authentication: AuthenticationData): IO[PasskeyRefused, String] =
    attempt("No challenge")(encode(authentication.getCollectedClientData.nn.getChallenge.nn.getValue.nn))

  /** A new credential, verified: what the application stores (with the user, a name and the time). */
  final case class NewCredential(
    credentialId:   String,
    publicKey:      Chunk[Byte],
    signatureCount: Long,
    transports:     Set[String],
  )

  def verifyRegistration(
    registration: RegistrationData,
    config:       PasskeyConfig,
    challenge:    String,
  ): IO[PasskeyRefused, NewCredential] =
    for {
      property <- serverProperty(config, challenge)
      _ <- attempt("Registration refused")(
        manager.verify(
          registration,
          RegistrationParameters(
            property,
            pubKeyCredParams,
            config.userVerification == UserVerification.Required,
            true,
          ),
        ),
      )
      credential <- attempt("No credential in the registration") {
        val authenticatorData = registration.getAttestationObject.nn.getAuthenticatorData.nn
        val attested = authenticatorData.getAttestedCredentialData.nn
        NewCredential(
          credentialId = encode(attested.getCredentialId.nn),
          publicKey = Chunk.fromArray(objectConverter.getCborMapper.nn.writeValueAsBytes(attested.getCOSEKey).nn),
          signatureCount = authenticatorData.getSignCount,
          transports = Option(registration.getTransports).fold(Set.empty[String])(_.asScala.map(_.getValue).toSet),
        )
      }
    } yield credential

  /** The credential id of a sign-in response, to look the stored credential up by. */
  def credentialIdOf(authentication: AuthenticationData): IO[PasskeyRefused, String] =
    attempt("No credential id")(encode(authentication.getCredentialId.nn))

  /** The user handle the authenticator returned with a sign-in, if any. */
  def userHandleOf(authentication: AuthenticationData): Option[Array[Byte]] = Option(authentication.getUserHandle)

  /** Verifies a sign-in against the stored `credential`: its signature over this challenge, from an allowed origin, for
    * this relying party, with the flags required, and a signature counter that went up. Returns the new counter.
    */
  def verifyAuthentication(
    authentication: AuthenticationData,
    credential:     PasskeyCredential[?],
    config:         PasskeyConfig,
    challenge:      String,
  ): IO[PasskeyRefused, Long] =
    for {
      property <- serverProperty(config, challenge)
      credentialId <- ZIO
        .fromOption(decode(credential.credentialId))
        .orElseFail(PasskeyRefused("Malformed stored credential id"))
      record <- attempt("Unreadable stored public key") {
        val key = objectConverter.getCborMapper.nn.readValue(credential.publicKey.toArray, classOf[COSEKey]).nn
        CredentialRecordImpl(
          NoneAttestationStatement(),
          null, // uvInitialized, backupEligible, backupState: not tracked
          null,
          null,
          credential.signatureCount,
          AttestedCredentialData(AAGUID.ZERO, credentialId, key),
          null,
          null,
          null,
          credential.transports.map(AuthenticatorTransport.create(_).nn).asJava,
        )
      }
      verified <- attempt("Sign-in refused")(
        manager
          .verify(
            authentication,
            AuthenticationParameters(
              property,
              record,
              null, // allowCredentials: any of the user's passkeys may sign in
              config.userVerification == UserVerification.Required,
              true,
            ),
          ).nn,
      )
    } yield verified.getAuthenticatorData.nn.getSignCount

}
