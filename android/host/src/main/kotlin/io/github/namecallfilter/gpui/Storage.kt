package io.github.namecallfilter.gpui

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import java.io.File
import java.io.FileNotFoundException
import java.security.KeyStore
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * The app's directories, preferences and secrets. The app's library has the arguments and the values of these methods in
 * `storage.rs`.
 */
internal class Storage(private val context: Context) {
	/**
	 * Where the methods read and write. They run one at a time in the order that they were called, as the main thread starts
	 * them, so that a read returns what a write before it wrote.
	 */
	private val disk = Dispatchers.IO.limitedParallelism(1)

	private val preferences by lazy { context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE) }

	private val secrets by lazy { File(context.noBackupFilesDir, SECRETS) }

	fun registerMethods() {
		GpuiHost.registerMethod("gpui.app_dirs") {
			withContext(disk) {
				mapOf(
					"files" to context.filesDir.path,
					"cache" to context.cacheDir.path,
					"no_backup" to context.noBackupFilesDir.path,
					"external_files" to context.getExternalFilesDir(null)?.path,
					"external_cache" to context.externalCacheDir?.path,
				)
			}
		}
		GpuiHost.registerMethod("gpui.read_preference") {
			val key = it.getString("key")
			withContext(disk) { preferences.getString(key, null) }
		}
		GpuiHost.registerMethod("gpui.write_preference") {
			val key = it.getString("key")
			val value = it.text("value")
			withContext(disk) {
				val editor = preferences.edit()
				if (value == null) editor.remove(key) else editor.putString(key, value)
				check(editor.commit()) { "the preferences could not be written" }
			}
		}
		GpuiHost.registerMethod("gpui.read_secret") {
			val key = it.getString("key")
			withContext(disk) { readSecret(key) }
		}
		GpuiHost.registerMethod("gpui.write_secret") {
			val key = it.getString("key")
			val value = it.text("value")
			withContext(disk) { writeSecret(key, value) }
		}
	}

	private fun readSecret(key: String): String? {
		val sealed = try {
			secretFile(key).readFully()
		} catch (_: FileNotFoundException) {
			return null
		}
		val cipher = Cipher.getInstance(TRANSFORMATION)
		cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(TAG_BITS, sealed, 0, IV_BYTES))
		cipher.updateAAD(key.toByteArray())
		return String(cipher.doFinal(sealed, IV_BYTES, sealed.size - IV_BYTES))
	}

	private fun writeSecret(key: String, value: String?) {
		val file = secretFile(key)
		if (value == null) return file.delete()
		val cipher = Cipher.getInstance(TRANSFORMATION)
		cipher.init(Cipher.ENCRYPT_MODE, secretKey())
		cipher.updateAAD(key.toByteArray())
		val sealed = cipher.iv + cipher.doFinal(value.toByteArray())
		secrets.mkdirs()
		val out = file.startWrite()
		try {
			out.write(sealed)
			file.finishWrite(out)
		} catch (e: Exception) {
			file.failWrite(out)
			throw e
		}
	}

	/** The file of the secret [key], named by a hash of it so that any key names a file. */
	private fun secretFile(key: String): AtomicFile {
		val hash = MessageDigest.getInstance("SHA-256").digest(key.toByteArray())
		return AtomicFile(File(secrets, hash.joinToString("") { "%02x".format(it) }))
	}

	/** The app's key in the Keystore, which is made the first time a secret is written. */
	private fun secretKey(): SecretKey {
		val keys = KeyStore.getInstance(KEYSTORE).apply { load(null) }
		(keys.getKey(KEY_ALIAS, null) as SecretKey?)?.let { return it }
		val spec = KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
			.setBlockModes(KeyProperties.BLOCK_MODE_GCM)
			.setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
			.setKeySize(256)
			.build()
		return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE).apply { init(spec) }.generateKey()
	}

	/** The text [name], or null where it is null. */
	private fun JSONObject.text(name: String): String? = if (isNull(name)) null else getString(name)

	companion object {
		/** The name of the `SharedPreferences` that the app's preferences are. */
		const val PREFERENCES = "io.github.namecallfilter.gpui.preferences"

		/** The directory, in the app's no-backup directory, of the files of its secrets. */
		const val SECRETS = "io.github.namecallfilter.gpui.secrets"

		/** The alias of the app's key in the Keystore. */
		const val KEY_ALIAS = "io.github.namecallfilter.gpui.secrets"

		private const val KEYSTORE = "AndroidKeyStore"
		private const val TRANSFORMATION = "AES/GCM/NoPadding"
		private const val IV_BYTES = 12
		private const val TAG_BITS = 128
	}
}
