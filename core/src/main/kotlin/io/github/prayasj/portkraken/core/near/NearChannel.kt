package io.github.prayasj.portkraken.core.near

import java.io.Closeable
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.net.Socket
import java.nio.ByteBuffer
import java.security.GeneralSecurityException
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.PublicKey
import java.security.SecureRandom
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import java.security.spec.X509EncodedKeySpec
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/** What two devices that met agreed on: [id] names it, [key] is known to them alone. */
class NearSession(val id: ByteArray, internal val key: ByteArray)

/**
 * A connection between two devices in the same network that nobody else can read or change. They meet with
 * fresh keys (ECDH) and show the player the same number ([code]) when nobody sits in between: the one who
 * connects promises its key before it sees the other's, so neither can be picked to make the numbers match.
 */
class NearChannel private constructor(
    private val socket: Socket, private val input: DataInputStream, private val output: DataOutputStream,
    sendKey: ByteArray, receiveKey: ByteArray,
    /** The number both devices show; null on a connection of two that met before. */
    val code: String?,
    /** What both have in common after they met, to connect again without a number. */
    private val common: ByteArray,
) : Closeable {
    private val sending = SecretKeySpec(sendKey, "AES")
    private val receiving = SecretKeySpec(receiveKey, "AES")
    private val seal = Cipher.getInstance(CIPHER)
    private val open = Cipher.getInstance(CIPHER)
    private var sent = 0L
    private var received = 0L

    fun send(bytes: ByteArray, length: Int = bytes.size) {
        // Never the same number twice under one key.
        seal.init(Cipher.ENCRYPT_MODE, sending, GCMParameterSpec(TAG * 8, nonce(sent++)))
        val sealed = seal.doFinal(bytes, 0, length)
        output.writeInt(sealed.size)
        output.write(sealed)
    }

    fun flush() = output.flush()

    /** What the other sent next. Throws when somebody touched it. */
    fun receive(): ByteArray {
        val size = input.readInt()
        if (size < TAG || size > MOST + TAG) throw IOException("bad frame")
        val sealed = ByteArray(size).also(input::readFully)
        return try {
            open.init(Cipher.DECRYPT_MODE, receiving, GCMParameterSpec(TAG * 8, nonce(received++)))
            open.doFinal(sealed)
        } catch (e: GeneralSecurityException) {
            throw IOException("bad frame", e)
        }
    }

    fun session(id: ByteArray) = NearSession(id, derive(common, id, "session"))

    /** How long to wait for the other; 0 for as long as it takes. */
    fun patience(ms: Int) { socket.soTimeout = ms }

    override fun close() = socket.close()

    companion object {
        /** The most in one [send]. */
        const val MOST = 1 shl 18
        private const val CIPHER = "AES/GCM/NoPadding"
        private const val TAG = 16
        private const val MAGIC = 0x504b4e31
        private const val MEET = 1
        private const val AGAIN = 2
        private const val HANDSHAKE_MS = 15_000
        private val random = SecureRandom()

        internal fun random(size: Int) = ByteArray(size).also(random::nextBytes)
        private fun nonce(n: Long) = ByteBuffer.allocate(12).putInt(0).putLong(n).array()

        private fun mac(key: ByteArray, vararg parts: ByteArray): ByteArray = Mac.getInstance("HmacSHA256").run {
            init(SecretKeySpec(key, "HmacSHA256"))
            parts.forEach(::update)
            doFinal()
        }

        /** HKDF with one block, which is all a key takes. */
        private fun derive(secret: ByteArray, salt: ByteArray, what: String) = mac(mac(salt, secret), what.toByteArray(), byteArrayOf(1))

        private fun hash(vararg parts: ByteArray) = MessageDigest.getInstance("SHA-256").run { parts.forEach(::update); digest() }

        private fun keys() = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1"), random) }.generateKeyPair()

        private fun publicKey(bytes: ByteArray, own: PublicKey): PublicKey {
            val key = KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(bytes)) as? ECPublicKey ?: throw IOException("bad key")
            val curve = (own as ECPublicKey).params.curve
            // A point that isn't on our curve would give the secret away bit by bit.
            if (key.params.curve != curve) throw IOException("bad key")
            val p = (curve.field as java.security.spec.ECFieldFp).p
            val (x, y) = key.w.affineX to key.w.affineY
            if (x.signum() < 0 || x >= p || y.signum() < 0 || y >= p || y.multiply(y).mod(p) != x.multiply(x).add(curve.a).multiply(x).add(curve.b).mod(p)) throw IOException("bad key")
            return key
        }

        private fun DataOutputStream.sized(bytes: ByteArray) { writeShort(bytes.size); write(bytes) }
        private fun DataInputStream.sized(): ByteArray = ByteArray(readUnsignedShort().also { if (it > 512) throw IOException("too long") }).also(::readFully)

        private fun streams(socket: Socket): Pair<DataInputStream, DataOutputStream> {
            socket.soTimeout = HANDSHAKE_MS
            socket.tcpNoDelay = true
            return DataInputStream(socket.getInputStream().buffered(1 shl 16)) to DataOutputStream(socket.getOutputStream().buffered(1 shl 16))
        }

        private fun made(socket: Socket, io: Pair<DataInputStream, DataOutputStream>, common: ByteArray, salt: ByteArray, asks: Boolean, code: String?): NearChannel {
            val asking = derive(common, salt, "asks")
            val answering = derive(common, salt, "answers")
            return NearChannel(socket, io.first, io.second, if (asks) asking else answering, if (asks) answering else asking, code, common)
        }

        private fun met(socket: Socket, io: Pair<DataInputStream, DataOutputStream>, own: java.security.KeyPair, other: PublicKey, all: ByteArray, asks: Boolean): NearChannel {
            val secret = KeyAgreement.getInstance("ECDH").run { init(own.private); doPhase(other, true); generateSecret() }
            val common = derive(secret, all, "portkraken")
            val number = (ByteBuffer.wrap(mac(common, "code".toByteArray())).int.toLong() and 0xffffffffL) % 1_000_000
            return made(socket, io, common, all, asks, number.toString().padStart(6, '0'))
        }

        private inline fun <T> careful(socket: Socket, block: () -> T): T = try {
            block()
        } catch (e: Exception) {
            socket.close()
            throw if (e is GeneralSecurityException || e is ClassCastException) IOException("no agreement", e) else e
        }

        /** Meets the device at the other end of [socket] for the first time. */
        fun meet(socket: Socket): NearChannel = careful(socket) {
            val io = streams(socket)
            val (input, output) = io
            val own = keys()
            val mine = own.public.encoded
            val nonce = random(16)
            output.writeInt(MAGIC)
            output.writeByte(MEET)
            output.write(hash(mine, nonce))
            output.flush()
            val theirs = input.sized()
            val theirNonce = ByteArray(16).also(input::readFully)
            output.sized(mine)
            output.write(nonce)
            output.flush()
            met(socket, io, own, publicKey(theirs, own.public), hash(mine, nonce, theirs, theirNonce), true)
        }

        /** Connects again to a device it met. Whether that one still knows the [session] shows in its first answer. */
        fun again(socket: Socket, session: NearSession): NearChannel = careful(socket) {
            val io = streams(socket)
            val nonce = random(16)
            io.second.apply { writeInt(MAGIC); writeByte(AGAIN); sized(session.id); write(nonce); flush() }
            val theirs = ByteArray(16).also(io.first::readFully)
            made(socket, io, session.key, nonce + theirs, true, null)
        }

        /** Takes a connection somebody made; [known] finds the session of one it met. */
        fun answer(socket: Socket, known: (ByteArray) -> NearSession?): NearChannel = careful(socket) {
            val io = streams(socket)
            val (input, output) = io
            if (input.readInt() != MAGIC) throw IOException("not one of us")
            when (input.readUnsignedByte()) {
                MEET -> {
                    val promise = ByteArray(32).also(input::readFully)
                    val own = keys()
                    val mine = own.public.encoded
                    val nonce = random(16)
                    output.sized(mine)
                    output.write(nonce)
                    output.flush()
                    val theirs = input.sized()
                    val theirNonce = ByteArray(16).also(input::readFully)
                    if (!MessageDigest.isEqual(promise, hash(theirs, theirNonce))) throw IOException("broken promise")
                    met(socket, io, own, publicKey(theirs, own.public), hash(theirs, theirNonce, mine, nonce), false)
                }
                AGAIN -> {
                    val session = known(input.sized()) ?: throw IOException("unknown")
                    val theirs = ByteArray(16).also(input::readFully)
                    val nonce = random(16)
                    output.write(nonce)
                    output.flush()
                    made(socket, io, session.key, theirs + nonce, false, null)
                }
                else -> throw IOException("not one of us")
            }
        }
    }
}
