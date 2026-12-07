/**
 *     Goodtime Productivity
 *     Copyright (C) Adrian Cotfas
 *
 *     This program is free software: you can redistribute it and/or modify
 *     it under the terms of the GNU General Public License as published by
 *     the Free Software Foundation, either version 3 of the License, or
 *     (at your option) any later version.
 *
 *     This program is distributed in the hope that it will be useful,
 *     but WITHOUT ANY WARRANTY; without even the implied warranty of
 *     MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 *     GNU General Public License for more details.
 *
 *     You should have received a copy of the GNU General Public License
 *     along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */
package com.apps.adrcotfas.goodtime.sync

import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import javax.net.ssl.KeyManager
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLServerSocket
import javax.net.ssl.SSLSocket
import javax.net.ssl.X509KeyManager
import javax.net.ssl.X509TrustManager

class LanIdentity(val certificate: X509Certificate, private val key: PrivateKey) {
    val id = certificate.deviceId()

    internal fun context(): SSLContext = SSLContext.getInstance("TLS").apply {
        init(arrayOf<KeyManager>(IdentityKeyManager(certificate, key)), arrayOf(SelfSignedLanCertificate), SecureRandom())
    }
}

internal class LanTls(identity: LanIdentity) {
    private val context = identity.context()

    fun listen(port: Int): SSLServerSocket =
        (context.serverSocketFactory.createServerSocket() as SSLServerSocket).apply {
            try {
                reuseAddress = true
                needClientAuth = true
                enabledProtocols = protocols(enabledProtocols)
                bind(InetSocketAddress(InetAddress.getByAddress(byteArrayOf(0, 0, 0, 0)), port), 8)
            } catch (failure: Exception) {
                close()
                throw failure
            }
        }

    fun connect(endpoint: LanEndpoint): SSLSocket {
        val raw = Socket()
        try {
            raw.connect(InetSocketAddress(endpoint.address(), endpoint.port), 3_500)
            val socket = context.socketFactory.createSocket(raw, endpoint.ip, endpoint.port, true) as SSLSocket
            socket.enabledProtocols = protocols(socket.enabledProtocols)
            socket.soTimeout = 5_000
            return socket
        } catch (failure: Exception) {
            raw.close()
            throw failure
        }
    }

    private fun protocols(supported: Array<String>) =
        supported.filter { it == "TLSv1.3" || it == "TLSv1.2" }.toTypedArray()
}

private class IdentityKeyManager(private val certificate: X509Certificate, private val key: PrivateKey) : X509KeyManager {
    private val aliases = arrayOf("goodtime-sync")
    override fun getClientAliases(keyType: String?, issuers: Array<out java.security.Principal>?) =
        aliases.takeIf { keyType == "EC" }
    override fun getServerAliases(keyType: String?, issuers: Array<out java.security.Principal>?) =
        getClientAliases(keyType, issuers)
    override fun chooseClientAlias(keyType: Array<out String>?, issuers: Array<out java.security.Principal>?, socket: Socket?) =
        aliases[0].takeIf { keyType?.contains("EC") == true }
    override fun chooseServerAlias(keyType: String?, issuers: Array<out java.security.Principal>?, socket: Socket?) =
        getServerAliases(keyType, issuers)?.first()
    override fun getCertificateChain(alias: String?) = arrayOf(certificate).takeIf { alias == aliases[0] }
    override fun getPrivateKey(alias: String?) = key.takeIf { alias == aliases[0] }
}

// A certificate identifies its TLS key holder. Application operations require a matching
// confirmed pin; an unknown key may only enter the interactive pairing handshake.
private object SelfSignedLanCertificate : X509TrustManager {
    override fun getAcceptedIssuers() = emptyArray<X509Certificate>()
    override fun checkClientTrusted(chain: Array<out X509Certificate>, authType: String) = check(chain)
    override fun checkServerTrusted(chain: Array<out X509Certificate>, authType: String) = check(chain)

    private fun check(chain: Array<out X509Certificate>) {
        val certificate = chain.singleOrNull() ?: throw CertificateException("Expected one device certificate")
        val key = certificate.publicKey as? java.security.interfaces.ECPublicKey
            ?: throw CertificateException("Expected an elliptic curve device key")
        if (key.params.curve.field.fieldSize != 256) throw CertificateException("Unexpected device key size")
        certificate.checkValidity()
        try {
            certificate.verify(key)
        } catch (e: java.security.GeneralSecurityException) {
            throw CertificateException("Invalid device certificate", e)
        }
    }
}

internal fun X509Certificate.deviceId(): String = sha256(publicKey.encoded).hex()
internal fun SSLSocket.peerId(): String = (session.peerCertificates.single() as X509Certificate).deviceId()
internal fun sha256(vararg fields: ByteArray): ByteArray = MessageDigest.getInstance("SHA-256").run {
    for (field in fields) update(field)
    digest()
}

internal fun ByteArray.hex() = joinToString("") { "%02x".format(it.toInt() and 0xff) }

internal fun String.hexBytes(): ByteArray {
    require(isDeviceId(this))
    return ByteArray(length / 2) { offset -> substring(offset * 2, offset * 2 + 2).toInt(16).toByte() }
}
