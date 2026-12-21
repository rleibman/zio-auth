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

import japgolly.scalajs.react.component.ScalaFn.Component
import japgolly.scalajs.react.extra.router.RouterCtl
import japgolly.scalajs.react.vdom.html_<^.*
import japgolly.scalajs.react.{CtorType, *}

case class RequestLostPasswordState(
  email: String = "",
  error: Option[String] = None,
)

val RequestLostPasswordPage: Component[RouterCtl[LoginPages], CtorType.Props] = ScalaFnComponent
  .withHooks[RouterCtl[LoginPages]]
  .useContext(AuthTexts.context)
  .useState(ClientAuthConfig())
  .useState(RequestLostPasswordState())
  .useState(false)
  .useEffectOnMountBy {
    (
      _,
      _, // texts
      config,
      _, // state
      _,
    ) =>
      AuthClient
        .clientAuthConfig()
        .map(c => config.modState(_ => c))
        .completeWith(_.get)
  }
  .render(
    (
      ctl,
      t,
      config,
      state,
      sent,
    ) =>
      <.div(
        <.h1(t.resetHeading),
        <.p(^.className := "instructions", t.resetIntro),
        <.div(
          ^.className := "form-container",
          <.form(
            ^.onSubmit ==> { e =>
              e.preventDefaultCB >>
                AuthClient
                  .requestLostPassword(PasswordRecoveryRequest(state.value.email, t.language))
                  .completeWith { _ =>
                    sent.modState(_ => true)
                  }
            },
            if (sent.value) {
              VdomArray(
                <.h2(^.key := "a", t.resetLinkSent),
                <.div(
                  ^.key := "b",
                  t.checkEmailForReset(state.value.email),
                ),
              )
            } else {
              VdomArray(
                <.div(
                  ^.key := "c",
                  <.label(t.emailAddress, ^.`for` := "email"),
                  <.input(
                    ^.id          := "email",
                    ^.name        := "email",
                    ^.placeholder := t.emailPlaceholder,
                    ^.required    := true,
                    ^.`type`      := "email",
                    ^.onChange ==> { (e: ReactEventFromInput) => state.modState(_.copy(email = e.target.value)) },
                  ),
                ),
                <.div(^.key := "d", <.button(^.`type` := "submit", t.requestReset)),
                state.value.error.fold(EmptyVdom)(e => <.div(^.key := "e", ^.className := "error", e)),
              )
            },
          ),
          <.div(
            ^.className := "other-instructions",
            t.rememberedPassword,
            <.a(
              ^.marginLeft := 5.px,
              t.signIn,
              ^.href := config.value.loginUrl,
              ^.onClick ==> { e => e.preventDefaultCB >> ctl.set(LoginPages.Login) },
            ),
          ),
        ),
      ),
  )
