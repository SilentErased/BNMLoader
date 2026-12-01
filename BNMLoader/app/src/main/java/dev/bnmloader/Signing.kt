package dev.bnmloader

import android.content.Context
import com.android.apksig.ApkSigner
import java.io.File
import java.security.KeyStore
import java.security.PrivateKey
import java.security.cert.X509Certificate

data class sign_cfg(val mode: String, val alias: String, val store_pass: String, val key_pass: String)

object Signing {
    private const val cfg_file = "signing.cfg"
    private const val custom_file = "custom_keystore.bin"
    private const val def_alias = "bnm"
    private const val def_pass = "android"

    fun current(ctx: Context): sign_cfg {
        val f = File(ctx.filesDir, cfg_file)
        if (!f.exists()) return sign_cfg("default", "", "", "")
        return try {
            val p = f.readText().trim().split("\n").associate { line ->
                val i = line.indexOf('=')
                if (i > 0) line.substring(0, i) to line.substring(i + 1) else line to ""
            }
            sign_cfg(p["mode"] ?: "default", p["alias"] ?: "", p["store_pass"] ?: "", p["key_pass"] ?: "")
        } catch (e: Exception) {
            sign_cfg("default", "", "", "")
        }
    }

    fun save(ctx: Context, mode: String, alias: String, store_pass: String, key_pass: String) {
        File(ctx.filesDir, cfg_file).writeText("mode=$mode\nalias=$alias\nstore_pass=$store_pass\nkey_pass=$key_pass\n")
    }

    fun reset(ctx: Context) {
        File(ctx.filesDir, cfg_file).delete()
        File(ctx.filesDir, custom_file).delete()
    }

    fun describe(ctx: Context): String {
        val c = current(ctx)
        return if (c.mode == "custom" && File(ctx.filesDir, custom_file).exists())
            "signing with custom keystore (alias: ${if (c.alias.isEmpty()) "auto" else c.alias})"
        else
            "signing with default embedded debug key"
    }

    fun open_keystore(f: File, alias_hint: String, store_pass: String): Pair<KeyStore, String> {
        val errors = ArrayList<String>()
        for (type in listOf("PKCS12", "JKS")) {
            try {
                val ks = KeyStore.getInstance(type)
                f.inputStream().use { ks.load(it, store_pass.toCharArray()) }
                val alias = if (alias_hint.isNotEmpty() && ks.isKeyEntry(alias_hint)) alias_hint
                else ks.aliases().toList().firstOrNull { ks.isKeyEntry(it) }
                    ?: throw IllegalStateException("no private key entries found in keystore")
                return Pair(ks, alias)
            } catch (e: Exception) {
                errors.add("$type: ${e.message}")
            }
        }
        throw IllegalStateException(errors.joinToString("; "))
    }

    fun signer(ctx: Context, log: (String) -> Unit): ApkSigner.SignerConfig {
        val c = current(ctx)
        if (c.mode == "custom") {
            val f = File(ctx.filesDir, custom_file)
            if (f.exists()) {
                try {
                    val (ks, alias) = open_keystore(f, c.alias, c.store_pass)
                    val key = ks.getKey(alias, c.key_pass.toCharArray()) as PrivateKey
                    val cert = ks.getCertificate(alias) as X509Certificate
                    log("signer: custom keystore, alias $alias")
                    return ApkSigner.SignerConfig.Builder(alias, key, listOf(cert)).build()
                } catch (e: Exception) {
                    log("custom keystore failed: ${e.message}")
                    log("falling back to default embedded debug key")
                }
            } else {
                log("custom keystore file missing, using default embedded debug key")
            }
        }
        val pass = def_pass.toCharArray()
        val ks = KeyStore.getInstance("PKCS12")
        ctx.assets.open("signing.p12").use { ks.load(it, pass) }
        log("signer: default embedded debug key")
        return ApkSigner.SignerConfig.Builder(def_alias, ks.getKey(def_alias, pass) as PrivateKey, listOf(ks.getCertificate(def_alias) as X509Certificate)).build()
    }
}
