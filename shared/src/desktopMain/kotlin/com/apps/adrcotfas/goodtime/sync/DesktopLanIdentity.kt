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

import com.sun.jna.platform.win32.Crypt32Util
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.math.BigInteger
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.security.spec.ECGenParameterSpec
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.Date
import org.bouncycastle.asn1.x500.X500Name
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder

internal fun desktopLanIdentity(root: Path): LanIdentity {
    val path = root.resolve("lan-identity.dpapi")
    val keyStore = KeyStore.getInstance("PKCS12")
    val password = CharArray(0)
    if (Files.exists(path)) {
        val plain = Crypt32Util.cryptUnprotectData(Files.readAllBytes(path))
        try {
            keyStore.load(ByteArrayInputStream(plain), password)
        } finally {
            plain.fill(0)
        }
    } else {
        keyStore.load(null, password)
        val (pair, certificate) = generateLanCertificate()
        keyStore.setKeyEntry("goodtime", pair.private, password, arrayOf(certificate))
        val output = ByteArrayOutputStream()
        keyStore.store(output, password)
        val plain = output.toByteArray()
        val temporary = Files.createTempFile(root, "lan-identity-", ".tmp")
        try {
            Files.write(temporary, Crypt32Util.cryptProtectData(plain))
            Files.move(temporary, path, StandardCopyOption.ATOMIC_MOVE)
        } finally {
            plain.fill(0)
            Files.deleteIfExists(temporary)
        }
    }
    val certificate = keyStore.getCertificate("goodtime") as X509Certificate
    return LanIdentity(certificate, keyStore.getKey("goodtime", password) as PrivateKey)
}

internal fun generateLanCertificate(): Pair<KeyPair, X509Certificate> {
    val keys = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()
    val subject = X500Name("CN=Goodtime-L Local Sync")
    val now = Instant.now()
    val builder = JcaX509v3CertificateBuilder(
        subject, BigInteger(128, SecureRandom()).setBit(127),
        Date.from(now.minus(1, ChronoUnit.DAYS)), Date.from(now.plus(7_300, ChronoUnit.DAYS)), subject, keys.public,
    )
    val signer = JcaContentSignerBuilder("SHA256withECDSA").build(keys.private)
    return keys to JcaX509CertificateConverter().getCertificate(builder.build(signer))
}
