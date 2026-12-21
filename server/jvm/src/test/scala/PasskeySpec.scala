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

import MockAuthEnvironment.{MockAuthEnvironment, MockAuthServer}
import auth.{*, given}
import auth.passkey.WebAuthn
import com.webauthn4j.data.*
import com.webauthn4j.data.attestation.statement.COSEAlgorithmIdentifier
import com.webauthn4j.data.client.Origin
import com.webauthn4j.data.client.challenge.DefaultChallenge
import com.webauthn4j.test.authenticator.webauthn.PackedAuthenticator
import com.webauthn4j.test.client.ClientPlatform
import com.webauthn4j.test.authenticator.webauthn.WebAuthnAuthenticatorAdaptor
import zio.*
import zio.http.*
import zio.json.*
import zio.json.ast.Json
import zio.test.*

import scala.jdk.CollectionConverters.*

/** Passkeys (#13), end to end through the routes, against webauthn4j's emulated browser and authenticator. */
object PasskeySpec extends ZIOSpec[MockAuthEnvironment] {

  // Its own store: AuthSpec counts revocation lookups, which these tests would add to.
  override def bootstrap: ULayer[MockAuthEnvironment] = MockAuthEnvironment.isolated

  private val zapp = TestServer.zapp

  private val mockServer: URIO[MockAuthEnvironment, MockAuthServer] =
    ZIO.service[AuthServer[MockUser, MockUserId, MockConnectionId]].map(_.asInstanceOf[MockAuthServer])

  private val goodOrigin = "http://example.com"

  /** A browser with its own authenticator (which keeps the passkeys it makes). */
  private def browser(origin: String = goodOrigin): UIO[ClientPlatform] =
    ZIO.succeed(ClientPlatform(Origin(origin), WebAuthnAuthenticatorAdaptor(PackedAuthenticator())))

  // ----------------------------------------------------------------------------------------------------------------
  // The browser's side: the server's JSON options into webauthn4j's types, and the emulator's answers into WebAuthn's
  // JSON forms, as navigator.credentials and PublicKeyCredential.toJSON() would give them.

  extension (json: Json) {

    private def field(name: String): Json = json.asObject.flatMap(_.get(name)).getOrElse(Json.Null)
    private def str(name:   String): String = field(name).asString.getOrElse("")
    private def bytes(name: String): Array[Byte] = WebAuthn.decode(str(name)).getOrElse(Array.emptyByteArray)

  }

  private def creationOptions(options: Json): PublicKeyCredentialCreationOptions = {
    val rp = options.field("rp")
    val user = options.field("user")
    PublicKeyCredentialCreationOptions(
      PublicKeyCredentialRpEntity(rp.str("id"), rp.str("name")),
      PublicKeyCredentialUserEntity(user.bytes("id"), user.str("name"), user.str("displayName")),
      DefaultChallenge(options.bytes("challenge")),
      options
        .field("pubKeyCredParams").asArray.toList.flatten
        .flatMap(_.field("alg").asNumber.map(_.value.longValue))
        .map(alg =>
          PublicKeyCredentialParameters(PublicKeyCredentialType.PUBLIC_KEY, COSEAlgorithmIdentifier.create(alg)),
        )
        .asJava,
      options.field("timeout").asNumber.map(n => java.lang.Long.valueOf(n.value.longValue)).orNull,
      List.empty[PublicKeyCredentialDescriptor].asJava,
      AuthenticatorSelectionCriteria(null, ResidentKeyRequirement.REQUIRED, UserVerificationRequirement.REQUIRED),
      AttestationConveyancePreference.NONE,
      null,
    )
  }

  private def requestOptions(
    options: Json,
    rpId:    Option[String] = None,
  ): PublicKeyCredentialRequestOptions =
    PublicKeyCredentialRequestOptions(
      DefaultChallenge(options.bytes("challenge")),
      options.field("timeout").asNumber.map(n => java.lang.Long.valueOf(n.value.longValue)).orNull,
      rpId.getOrElse(options.str("rpId")),
      List.empty[PublicKeyCredentialDescriptor].asJava,
      UserVerificationRequirement.REQUIRED,
      null,
    )

  private def b64(bytes: Array[Byte] | Null): Json = Option(bytes).fold(Json.Null)(b => Json.Str(WebAuthn.encode(b)))

  /** `navigator.credentials.create`, as JSON (WebAuthn's RegistrationResponseJSON). */
  private def create(
    platform: ClientPlatform,
    options:  Json,
  ): Task[Json] =
    ZIO.attempt {
      val credential = platform.create(creationOptions(options)).nn
      val response = credential.getResponse.nn
      Json.Obj(
        "id"    -> Json.Str(WebAuthn.encode(credential.getRawId.nn)),
        "rawId" -> Json.Str(WebAuthn.encode(credential.getRawId.nn)),
        "type"  -> Json.Str("public-key"),
        "response" -> Json.Obj(
          "clientDataJSON"    -> b64(response.getClientDataJSON),
          "attestationObject" -> b64(response.getAttestationObject),
          "transports"        -> Json.Arr(Json.Str("internal")),
        ),
        "clientExtensionResults" -> Json.Obj(),
      )
    }

  /** `navigator.credentials.get`, as JSON (WebAuthn's AuthenticationResponseJSON). */
  private def get(
    platform: ClientPlatform,
    options:  Json,
    rpId:     Option[String] = None,
  ): Task[Json] =
    ZIO.attempt {
      val credential = platform.get(requestOptions(options, rpId)).nn
      val response = credential.getResponse.nn
      Json.Obj(
        "id"    -> Json.Str(WebAuthn.encode(credential.getRawId.nn)),
        "rawId" -> Json.Str(WebAuthn.encode(credential.getRawId.nn)),
        "type"  -> Json.Str("public-key"),
        "response" -> Json.Obj(
          "clientDataJSON"    -> b64(response.getClientDataJSON),
          "authenticatorData" -> b64(response.getAuthenticatorData),
          "signature"         -> b64(response.getSignature),
          "userHandle"        -> b64(response.getUserHandle),
        ),
        "clientExtensionResults" -> Json.Obj(),
      )
    }

  // ----------------------------------------------------------------------------------------------------------------
  // The server's side, through the routes.

  private def bodyJson(response: Response): Task[Json] =
    response.body.asString.flatMap(s => ZIO.fromEither(s.fromJson[Json]).mapError(Exception(_)))

  private def accessToken(response: Response): String =
    response.header(Header.Authorization).fold("")(_.renderedValue.stripPrefix("Bearer "))

  private def setCookie(
    response: Response,
    name:     String,
  ): Option[Cookie.Response] = response.headers(Header.SetCookie).map(_.value).find(_.name == name)

  private def run(request: Request): ZIO[Scope & MockAuthEnvironment, Any, Response] = zapp.flatMap(_.run(request))

  /** A new user of its own for each test, so that tests running side by side (one deletes its user) can't meet. */
  private def newUser: ZIO[MockAuthEnvironment, Any, MockUser] =
    for {
      server <- mockServer
      id     <- TokenClaims.randomId
      user   <- server.createUser(s"Passkey user $id", s"passkey-$id@example.com", s"password-$id")
    } yield user

  /** Signs in with the password, for a session to add a passkey in. */
  private def passwordToken(user: MockUser): ZIO[Scope & MockAuthEnvironment, Any, String] =
    for {
      config <- ZIO.service[AuthConfig]
      body = Json.Obj("email" -> Json.Str(user.email), "password" -> Json.Str(user.password)).toJson
      r <- run(Request.post(config.loginUrl, Body.fromString(body)))
    } yield accessToken(r)

  /** Begins a registration in `token`'s session; the options. */
  private def beginRegistration(token: String): ZIO[Scope & MockAuthEnvironment, Any, Json] =
    for {
      config <- ZIO.service[AuthConfig]
      r <- run(Request.post(config.passkeyRegisterBeginUrl, Body.empty).addHeader(Header.Authorization.Bearer(token)))
      options <- bodyJson(r)
    } yield options

  private def finishRegistration(
    token:      String,
    credential: Json,
    name:       String = "My laptop",
  ): ZIO[Scope & MockAuthEnvironment, Any, Response] =
    for {
      config <- ZIO.service[AuthConfig]
      r <- run(
        Request
          .post(
            config.passkeyRegisterFinishUrl,
            Body.fromString(PasskeyRegistrationRequest(name, credential).toJson),
          )
          .addHeader(Header.Authorization.Bearer(token)),
      )
    } yield r

  /** Adds a passkey on `platform` to `user`'s account. */
  private def register(
    platform: ClientPlatform,
    user:     MockUser,
  ): ZIO[Scope & MockAuthEnvironment, Any, Response] =
    for {
      token      <- passwordToken(user)
      options    <- beginRegistration(token)
      credential <- create(platform, options)
      r          <- finishRegistration(token, credential)
    } yield r

  /** Begins a sign-in: the options and the challenge cookie. */
  private def beginSignIn: ZIO[Scope & MockAuthEnvironment, Any, (Json, Option[Cookie.Response])] =
    for {
      config  <- ZIO.service[AuthConfig]
      r       <- run(Request.post(config.passkeyLoginBeginUrl, Body.empty))
      options <- bodyJson(r)
    } yield (options, setCookie(r, config.passkeyChallengeCookieName))

  private def finishSignIn(
    credential: Json,
    cookie:     Option[Cookie.Response],
  ): ZIO[Scope & MockAuthEnvironment, Any, Response] =
    for {
      config <- ZIO.service[AuthConfig]
      body = Json.Obj("credential" -> credential, "connectionId" -> Json.Null).toJson
      request = Request.post(config.passkeyLoginFinishUrl, Body.fromString(body))
      r <- run(cookie.fold(request)(c => request.addCookie(Cookie.Request(c.name, c.content))))
    } yield r

  /** A whole sign-in with the passkey on `platform`. */
  private def signIn(
    platform: ClientPlatform,
    rpId:     Option[String] = None,
  ): ZIO[Scope & MockAuthEnvironment, Any, Response] =
    for {
      (options, cookie) <- beginSignIn
      credential        <- get(platform, options, rpId)
      r                 <- finishSignIn(credential, cookie)
    } yield r

  override def spec: Spec[MockAuthEnvironment & TestEnvironment & Scope, Any] =
    suite("PasskeySpec")(
      test("a passkey added in a session signs in, with the same session a password gives, and its use is recorded") {
        for {
          u          <- newUser
          platform   <- browser()
          registered <- register(platform, u)
          added      <- registered.body.asString.map(_.fromJson[PasskeyInfo])
          signedIn   <- signIn(platform)
          user       <- signedIn.body.asString.map(_.fromJson[MockUser])
          config     <- ZIO.service[AuthConfig]
          secured    <- run(Request.get("api/secured").addHeader(Header.Authorization.Bearer(accessToken(signedIn))))
          listed <- run(Request.get(config.passkeysUrl).addHeader(Header.Authorization.Bearer(accessToken(signedIn))))
          infos  <- listed.body.asString.map(_.fromJson[List[PasskeyInfo]])
        } yield assertTrue(
          registered.status.isSuccess,
          added.exists(info => info.name == "My laptop" && info.lastUsedAt.isEmpty),
          signedIn.status.isSuccess,
          user.exists(_.email == u.email),
          setCookie(signedIn, config.refreshTokenName).exists(_.content.nonEmpty),
          secured.status.isSuccess,
          infos.exists(list => list.size == 1 && list.head.name == "My laptop" && list.head.lastUsedAt.isDefined),
        )
      },
      test("the options name the user by an opaque handle, not their key, and ask for a discoverable passkey") {
        for {
          u       <- newUser
          token   <- passwordToken(u)
          options <- beginRegistration(token)
          handle = options.field("user").str("id")
        } yield assertTrue(
          handle.nonEmpty,
          // 32 bytes of HMAC, not the user's key
          WebAuthn.decode(handle).exists(_.length == 32),
          !WebAuthn.decode(handle).exists(b => String(b, "UTF-8").contains(u.userId.toJson)),
          options.field("user").str("name") == u.email,
          options.field("authenticatorSelection").str("residentKey") == "required",
          options.field("authenticatorSelection").str("userVerification") == "required",
          options.field("rp").str("id") == "example.com",
        )
      },
      test("a replayed sign-in is refused: its challenge was used") {
        for {
          u                 <- newUser
          platform          <- browser()
          _                 <- register(platform, u)
          (options, cookie) <- beginSignIn
          credential        <- get(platform, options)
          first             <- finishSignIn(credential, cookie)
          replay            <- finishSignIn(credential, cookie)
        } yield assertTrue(first.status.isSuccess, replay.status == Status.Unauthorized)
      },
      test("a replayed registration is refused, and adds nothing") {
        for {
          u          <- newUser
          platform   <- browser()
          token      <- passwordToken(u)
          options    <- beginRegistration(token)
          credential <- create(platform, options)
          first      <- finishRegistration(token, credential)
          replay     <- finishRegistration(token, credential)
          server     <- mockServer
          stored     <- server.passkeysByUser(u.userId)
        } yield assertTrue(first.status.isSuccess, replay.status == Status.BadRequest, stored.size == 1)
      },
      test("an unknown credential is refused") {
        for {
          u        <- newUser
          platform <- browser()
          // The authenticator makes the passkey, but the registration is never finished.
          token   <- passwordToken(u)
          options <- beginRegistration(token)
          _       <- create(platform, options)
          server  <- mockServer
          before  <- server.refusedSignIns.get
          r       <- signIn(platform)
          after   <- server.refusedSignIns.get
          // An unknown credential names no account: there is no one to tell.
        } yield assertTrue(r.status == Status.Unauthorized, accessToken(r).isEmpty, after == before)
      },
      test("a sign-in from another origin is refused") {
        for {
          u        <- newUser
          platform <- browser()
          _        <- register(platform, u)
          _        <- ZIO.succeed(platform.setOrigin(Origin("http://evil.example")))
          r        <- signIn(platform)
          server   <- mockServer
          refused  <- server.refusedSignIns.get
        } yield assertTrue(r.status == Status.Unauthorized, refused.headOption.exists(_._1 == u.userId))
      },
      test("a registration from another origin is refused") {
        for {
          u        <- newUser
          platform <- browser("http://evil.example")
          r        <- register(platform, u)
        } yield assertTrue(r.status == Status.BadRequest)
      },
      test("a registration for another relying party id is refused") {
        for {
          u        <- newUser
          platform <- browser()
          token    <- passwordToken(u)
          options  <- beginRegistration(token)
          // The page asks the authenticator for a passkey scoped to another site.
          evil = Json.Obj(
            options.asObject.get.fields.map {
              case ("rp", _) => "rp" -> Json.Obj("id" -> Json.Str("evil.example"), "name" -> Json.Str("Evil"))
              case other     => other
            },
          )
          credential <- create(platform, evil)
          r          <- finishRegistration(token, credential)
        } yield assertTrue(r.status == Status.BadRequest)
      },
      test("a sign-in for another relying party id is refused") {
        for {
          u        <- newUser
          platform <- browser()
          token    <- passwordToken(u)
          options  <- beginRegistration(token)
          evilRp = MockAuthEnvironment.passkeyConfig.copy(rpId = "evil.example")
          evil = Json.Obj(
            options.asObject.get.fields.map {
              case ("rp", _) => "rp" -> Json.Obj("id" -> Json.Str("evil.example"), "name" -> Json.Str("Evil"))
              case other     => other
            },
          )
          // A genuine passkey for user 7, but made for evil.example, stored as if it had been registered here.
          credential   <- create(platform, evil)
          registration <- WebAuthn.parseRegistration(credential.toJson)
          created      <- WebAuthn.verifyRegistration(registration, evilRp, options.str("challenge"))
          server       <- mockServer
          now          <- Clock.instant
          _ <- server.storePasskey(
            auth.passkey.PasskeyCredential(
              created.credentialId,
              u.userId,
              created.publicKey,
              created.signatureCount,
              created.transports,
              "evil",
              now,
              None,
            ),
          )
          r <- signIn(platform, rpId = Some("evil.example"))
        } yield assertTrue(r.status == Status.Unauthorized)
      },
      test("a signature counter that went backwards is refused (a cloned authenticator)") {
        for {
          u        <- newUser
          platform <- browser()
          _        <- register(platform, u)
          first    <- signIn(platform)
          second   <- signIn(platform) // the counter goes up with each use
          server   <- mockServer
          stored   <- server.passkeysByUser(u.userId)
          _        <- ZIO.foreachDiscard(stored)(c => server.setPasskeyCounter(c.credentialId, c.signatureCount + 1000))
          third    <- signIn(platform)
          refused  <- server.refusedSignIns.get
        } yield assertTrue(
          first.status.isSuccess,
          second.status.isSuccess,
          stored.forall(_.signatureCount > 0),
          third.status == Status.Unauthorized,
          refused.exists(_._1 == u.userId),
        )
      },
      test("of two sign-ins verified against the same counter (a cloned authenticator, at once), only one gets in") {
        for {
          u        <- newUser
          platform <- browser()
          _        <- register(platform, u)
          first    <- signIn(platform)
          server   <- mockServer
          before   <- server.passkeysByUser(u.userId)
          second   <- signIn(platform)
          // The third reads the passkey as it was before the second recorded its use, as if the two ran at once.
          _     <- ZIO.foreachDiscard(before)(server.staleNextRead)
          third <- signIn(platform)
          after <- server.passkeysByUser(u.userId)
        } yield assertTrue(
          first.status.isSuccess,
          second.status.isSuccess,
          before.forall(_.signatureCount > 0),
          third.status == Status.Unauthorized,
          after.map(_.signatureCount) != before.map(_.signatureCount),
        )
      },
      test("a sign-in finished without the challenge's cookie is refused (login CSRF)") {
        for {
          u            <- newUser
          platform     <- browser()
          _            <- register(platform, u)
          (options, _) <- beginSignIn
          credential   <- get(platform, options)
          r            <- finishSignIn(credential, None)
        } yield assertTrue(r.status == Status.Unauthorized)
      },
      test("adding a passkey needs a session") {
        for {
          config <- ZIO.service[AuthConfig]
          r      <- run(Request.post(config.passkeyRegisterBeginUrl, Body.empty))
        } yield assertTrue(r.status == Status.Unauthorized)
      },
      test("a removed passkey no longer signs in; another user can't remove it") {
        for {
          u        <- newUser
          other    <- newUser
          platform <- browser()
          _        <- register(platform, u)
          config   <- ZIO.service[AuthConfig]
          server   <- mockServer
          stored   <- server.passkeysByUser(u.userId)
          id = stored.headOption.fold("")(_.credentialId)
          other   <- passwordToken(other)
          refused <- run(Request.delete(s"${config.passkeysUrl}/$id").addHeader(Header.Authorization.Bearer(other)))
          stillIn <- signIn(platform)
          owner   <- passwordToken(u)
          removed <- run(Request.delete(s"${config.passkeysUrl}/$id").addHeader(Header.Authorization.Bearer(owner)))
          left    <- removed.body.asString.map(_.fromJson[List[PasskeyInfo]])
          after   <- signIn(platform)
        } yield assertTrue(
          left == Right(Nil),
          refused.status == Status.NotFound,
          stillIn.status.isSuccess,
          removed.status.isSuccess,
          after.status == Status.Unauthorized,
        )
      },
      test("a deleted user's passkey doesn't sign in") {
        for {
          u        <- newUser
          platform <- browser()
          _        <- register(platform, u)
          server   <- mockServer
          _        <- server.deleteUser(u.userId)
          r        <- signIn(platform)
        } yield assertTrue(r.status == Status.Unauthorized)
      },
      test("the client configuration names the passkey routes") {
        for {
          config <- ZIO.service[AuthConfig]
          r      <- run(Request.get("api/clientAuthConfig"))
          client <- r.body.asString.map(_.fromJson[ClientAuthConfig])
        } yield assertTrue(
          client.exists(_.passkeysEnabled),
          client.exists(_.passkeyLoginFinishUrl == config.passkeyLoginFinishUrl),
        )
      },
    )

}
