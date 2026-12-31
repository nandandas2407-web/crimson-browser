package com.contextdev.bloodbrowser.engine

import android.content.Context
import android.util.Base64
import java.io.File
import java.security.KeyStore
import java.security.cert.X509Certificate
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager

/**
 * Exports Android's system trusted root CA certificates (including Android 14+ Conscrypt APEX roots)
 * to a single PEM bundle in app-private storage so Blood Browser's native TLS stack verifies HTTPS.
 */
object CaBundleExporter {
    fun ensureBundle(context: Context): String? {
        val out = File(context.filesDir, "ca-bundle.pem")
        if (out.exists() && out.length() > 10_000) {
            val valid = try {
                out.bufferedReader().use { it.readLine()?.contains("BEGIN CERTIFICATE") == true }
            } catch (_: Exception) {
                false
            }
            if (valid) return out.absolutePath
        }
        return try {
            val certs = collectSystemCertificates()
            if (certs.isEmpty()) return null
            val sb = StringBuilder(certs.size * 1800)
            certs.forEach { cert ->
                sb.append("-----BEGIN CERTIFICATE-----\n")
                sb.append(Base64.encodeToString(cert.encoded, Base64.DEFAULT))
                sb.append("-----END CERTIFICATE-----\n")
            }
            out.writeText(sb.toString())
            out.absolutePath
        } catch (_: Exception) {
            null
        }
    }

    private fun collectSystemCertificates(): List<X509Certificate> {
        val out = LinkedHashMap<String, X509Certificate>()
        // 1. Default TrustManagerFactory
        try {
            val tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
            tmf.init(null as KeyStore?)
            tmf.trustManagers.filterIsInstance<X509TrustManager>().forEach { tm ->
                tm.acceptedIssuers.forEach { cert -> out[cert.subjectX500Principal.name + cert.serialNumber] = cert }
            }
        } catch (_: Exception) {
        }
        // 2. AndroidCAStore fallback
        if (out.isEmpty()) {
            try {
                val ks = KeyStore.getInstance("AndroidCAStore").apply { load(null) }
                val aliases = ks.aliases()
                while (aliases.hasMoreElements()) {
                    val cert = ks.getCertificate(aliases.nextElement())
                    if (cert is X509Certificate) {
                        out[cert.subjectX500Principal.name + cert.serialNumber] = cert
                    }
                }
            } catch (_: Exception) {
            }
        }
        return out.values.toList()
    }
}
