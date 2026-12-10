package io.github.namecallfilter.gpui

import android.app.Activity
import android.os.CancellationSignal
import androidx.credentials.CreateCredentialResponse
import androidx.credentials.CreatePublicKeyCredentialRequest
import androidx.credentials.CreatePublicKeyCredentialResponse
import androidx.credentials.CredentialManager
import androidx.credentials.CredentialManagerCallback
import androidx.credentials.GetCredentialRequest
import androidx.credentials.GetCredentialResponse
import androidx.credentials.GetPublicKeyCredentialOption
import androidx.credentials.PublicKeyCredential
import androidx.credentials.exceptions.CreateCredentialCancellationException
import androidx.credentials.exceptions.CreateCredentialException
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import org.json.JSONObject

/** Passkeys, which Android's Credential Manager makes and signs in with, as the app reaches them with the Rust `CreatePasskey` and `GetPasskey`. */
internal object Passkeys {
	fun registerMethods() {
		GpuiHost.registerMethod("gpui.create_passkey") { arguments ->
			val request = CreatePublicKeyCredentialRequest(arguments.getString("request_json"))
			try {
				val response = ask<CreateCredentialResponse, CreateCredentialException> { activity, signal, callback ->
					CredentialManager.create(activity).createCredentialAsync(activity, request, signal, activity.mainExecutor, callback)
				}
				(response as CreatePublicKeyCredentialResponse).registrationResponseJson
			} catch (e: CreateCredentialCancellationException) {
				null
			}
		}
		GpuiHost.registerMethod("gpui.get_passkey") { arguments ->
			val request = GetCredentialRequest(listOf(GetPublicKeyCredentialOption(arguments.getString("request_json"))))
			try {
				val response = ask<GetCredentialResponse, GetCredentialException> { activity, signal, callback ->
					CredentialManager.create(activity).getCredentialAsync(activity, request, signal, activity.mainExecutor, callback)
				}
				val credential = response.credential as PublicKeyCredential
				JSONObject().put("outcome", "signed").put("response_json", credential.authenticationResponseJson)
			} catch (e: GetCredentialCancellationException) {
				JSONObject().put("outcome", "cancelled")
			} catch (e: NoCredentialException) {
				JSONObject().put("outcome", "no_passkey")
			}
		}
	}

	/**
	 * What the Credential Manager gives the callback of the request that [start] makes in the Activity that shows the app.
	 * The request goes on if Android makes that Activity again, as the Credential Manager's own Activity hands back the
	 * user's choice, and is cancelled once the app drops the call.
	 */
	private suspend fun <R, E : Exception> ask(start: (Activity, CancellationSignal, CredentialManagerCallback<R, E>) -> Unit): R {
		val done = CompletableDeferred<R>()
		val signal = CancellationSignal()
		val callback = object : CredentialManagerCallback<R, E> {
			override fun onResult(result: R) {
				done.complete(result)
			}

			override fun onError(e: E) {
				done.completeExceptionally(e)
			}
		}
		GpuiHost.withActivity { start(it, signal, callback) }
		try {
			return done.await()
		} catch (e: CancellationException) {
			signal.cancel()
			throw e
		}
	}
}
