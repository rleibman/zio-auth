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

import japgolly.scalajs.react.*
import japgolly.scalajs.react.vdom.html_<^.*

/** Adding a passkey to the signed-in user's account (#13), for an application's settings page: a name for the passkey,
  * then the browser's own prompt to make one.
  *
  * {{{
  * AddPasskey(onAdded = info => refreshMyPasskeyList)
  * }}}
  *
  * Renders nothing if the server has no passkeys configured, and says so if the browser can't make one. Styled by CSS
  * classes: `auth-add-passkey`, `error`, `success`.
  *
  * @param onAdded
  *   called with the passkey once the server has stored it
  */
object AddPasskey {

  case class Props(onAdded: PasskeyInfo => Callback)

  private case class State(
    name:    String = "",
    busy:    Boolean = false,
    error:   Option[String] = None,
    success: Option[String] = None,
  )

  val component = ScalaFnComponent
    .withHooks[Props]
    .useContext(AuthTexts.context)
    .useState(ClientAuthConfig())
    .useState(State())
    .useEffectOnMountBy {
      (
        _,
        _, // texts
        config,
        _,
      ) =>
        AuthClient.clientAuthConfig().map(c => config.setState(c)).completeWith(_.get)
    }
    .render {
      (
        props,
        t,
        config,
        state,
      ) =>
        if (!config.value.passkeysEnabled) EmptyVdom
        else if (!AuthClient.passkeysSupported)
          <.div(^.className := "auth-add-passkey", t.cantMakePasskeys)
        else
          <.form(
            ^.className := "auth-add-passkey",
            ^.onSubmit ==> { e =>
              val name = state.value.name.trim
              e.preventDefaultCB >>
                state.modState(_.copy(busy = true, error = None, success = None)) >>
                AuthClient
                  .addPasskey(name, t)
                  .map {
                    case Left(error) => state.modState(_.copy(busy = false, error = Some(error)))
                    case Right(info) =>
                      state.setState(State(success = Some(t.passkeyAdded(info.name)))) >> props.onAdded(info)
                  }
                  .completeWith(_.get)
            },
            <.label(t.passkeyName, ^.`for` := "passkeyName"),
            <.input(
              ^.id          := "passkeyName",
              ^.name        := "passkeyName",
              ^.placeholder := t.passkeyNamePlaceholder,
              ^.required    := true,
              ^.maxLength   := 100,
              ^.value       := state.value.name,
              ^.onChange ==> { (e: ReactEventFromInput) =>
                val value = e.target.value
                state.modState(_.copy(name = value))
              },
            ),
            <.button(^.`type` := "submit", ^.disabled := state.value.busy, t.addPasskey),
            state.value.error.fold(EmptyVdom)(e => <.div(^.className := "error", e)),
            state.value.success.fold(EmptyVdom)(m => <.div(^.className := "success", m)),
          )
    }

  def apply(onAdded: PasskeyInfo => Callback = _ => Callback.empty) = component(Props(onAdded))

}
