package com.womensafety.eps.backend

import com.fasterxml.jackson.core.type.TypeReference
import java.nio.file.Files
import java.security.MessageDigest
import java.security.SecureRandom
import java.sql.Connection
import java.sql.DriverManager
import java.sql.Statement
import java.time.Instant
import java.util.Base64
import java.util.UUID
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

private const val PASSWORD_ITERATIONS = 200_000
private const val PASSWORD_KEY_LENGTH = 256

private val stringListType = object : TypeReference<List<String>>() {}
private val secureRandom = SecureRandom()

data class CachedDecisionRow(
    val segmentId: String,
    val routeId: String?,
    val safetyStatus: SafetyStatus,
    val confidence: Float,
    val explanation: String,
    val keywords: List<String>,
    val crimeTypes: List<String>,
    val sourcesCount: Int,
    val modelUsed: String,
    val reasoningContent: String?,
    val createdAt: Long,
    val expiresAt: Long
)

class DuplicateUsernameException(message: String) : IllegalStateException(message)

object DatabaseManager {
    @Volatile
    private var initialized = false

    private val lock = Any()
    private val jdbcUrl: String = "jdbc:sqlite:${AppConfig.sqlitePath.toString().replace('\\', '/') }"

    fun initialize() {
        if (initialized) {
            return
        }

        synchronized(lock) {
            if (initialized) {
                return
            }

            AppConfig.sqlitePath.parent?.let { Files.createDirectories(it) }
            Class.forName("org.sqlite.JDBC")

            connection().use { conn ->
                createSchema(conn)
            }

            initialized = true
        }
    }

    fun testConnection(): Boolean {
        return try {
            connection().use { conn ->
                conn.createStatement().use { stmt ->
                    stmt.executeQuery("SELECT 1")
                }
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    fun registerUser(username: String, password: String): AuthResponse {
        val normalizedUsername = normalizeUsername(username)
        if (normalizedUsername.length < 3) {
            throw IllegalArgumentException("Username must be at least 3 characters")
        }
        if (password.trim().length < 6) {
            throw IllegalArgumentException("Password must be at least 6 characters")
        }

        connection().use { conn ->
            conn.prepareStatement("SELECT id FROM users WHERE username = ?").use { stmt ->
                stmt.setString(1, normalizedUsername)
                stmt.executeQuery().use { resultSet ->
                    if (resultSet.next()) {
                        throw DuplicateUsernameException("Username already taken")
                    }
                }
            }

            val userId = conn.prepareStatement(
                "INSERT INTO users (username, password_hash, created_at) VALUES (?, ?, ?)",
                Statement.RETURN_GENERATED_KEYS
            ).use { stmt ->
                stmt.setString(1, normalizedUsername)
                stmt.setString(2, hashPassword(password))
                stmt.setLong(3, now())
                stmt.executeUpdate()
                stmt.generatedKeys.use { keys ->
                    if (keys.next()) {
                        keys.getInt(1)
                    } else {
                        error("Failed to create user")
                    }
                }
            }

            val token = createSession(conn, userId)
            return AuthResponse(token = token, username = normalizedUsername)
        }
    }

    fun loginUser(username: String, password: String): AuthResponse {
        val normalizedUsername = normalizeUsername(username)
        connection().use { conn ->
            conn.prepareStatement("SELECT id, password_hash FROM users WHERE username = ?").use { stmt ->
                stmt.setString(1, normalizedUsername)
                stmt.executeQuery().use { resultSet ->
                    if (!resultSet.next()) {
                        throw IllegalArgumentException("Invalid username or password")
                    }

                    val userId = resultSet.getInt("id")
                    val passwordHash = resultSet.getString("password_hash")
                    if (!verifyPassword(password, passwordHash)) {
                        throw IllegalArgumentException("Invalid username or password")
                    }

                    val token = createSession(conn, userId)
                    return AuthResponse(token = token, username = normalizedUsername)
                }
            }
        }
    }

    fun logout(token: String) {
        if (token.isBlank()) {
            return
        }
        connection().use { conn ->
            conn.prepareStatement("DELETE FROM sessions WHERE token = ?").use { stmt ->
                stmt.setString(1, token)
                stmt.executeUpdate()
            }
        }
    }

    fun currentUser(token: String): UserInfo? {
        if (token.isBlank()) {
            return null
        }

        connection().use { conn ->
            conn.prepareStatement(
                """
                SELECT u.id AS user_id, u.username AS username
                FROM sessions s
                JOIN users u ON u.id = s.user_id
                WHERE s.token = ? AND s.expires_at > ?
                """.trimIndent()
            ).use { stmt ->
                stmt.setString(1, token)
                stmt.setLong(2, now())
                stmt.executeQuery().use { resultSet ->
                    return if (resultSet.next()) {
                        UserInfo(
                            id = resultSet.getInt("user_id"),
                            username = resultSet.getString("username")
                        )
                    } else {
                        null
                    }
                }
            }
        }
    }

    fun listContacts(userId: Int): List<ContactDto> {
        connection().use { conn ->
            conn.prepareStatement(
                "SELECT id, name, phone, email FROM contacts WHERE user_id = ? ORDER BY created_at ASC"
            ).use { stmt ->
                stmt.setInt(1, userId)
                stmt.executeQuery().use { resultSet ->
                    val contacts = mutableListOf<ContactDto>()
                    while (resultSet.next()) {
                        contacts.add(
                            ContactDto(
                                id = resultSet.getString("id"),
                                name = resultSet.getString("name"),
                                phone = resultSet.getString("phone") ?: "",
                                email = resultSet.getString("email") ?: ""
                            )
                        )
                    }
                    return contacts
                }
            }
        }
    }

    fun addContact(userId: Int, request: ContactRequest): ContactDto {
        val name = request.name.trim()
        val phone = request.phone.trim()
        val email = request.email.trim()
        if (name.isBlank() || (phone.isBlank() && email.isBlank())) {
            throw IllegalArgumentException("Name and at least phone or email required")
        }

        val contact = ContactDto(
            id = UUID.randomUUID().toString().replace("-", "").take(16),
            name = name,
            phone = phone,
            email = email
        )

        connection().use { conn ->
            conn.prepareStatement(
                "INSERT INTO contacts (id, user_id, name, phone, email, created_at) VALUES (?, ?, ?, ?, ?, ?)"
            ).use { stmt ->
                stmt.setString(1, contact.id)
                stmt.setInt(2, userId)
                stmt.setString(3, contact.name)
                stmt.setString(4, contact.phone)
                stmt.setString(5, contact.email)
                stmt.setLong(6, now())
                stmt.executeUpdate()
            }
        }

        return contact
    }

    fun deleteContact(userId: Int, contactId: String): Boolean {
        connection().use { conn ->
            conn.prepareStatement("DELETE FROM contacts WHERE id = ? AND user_id = ?").use { stmt ->
                stmt.setString(1, contactId)
                stmt.setInt(2, userId)
                return stmt.executeUpdate() > 0
            }
        }
    }

    fun saveDecision(
        segmentId: String,
        routeId: String?,
        result: SegmentResult,
        reasoningContent: String?,
        modelUsed: String
    ) {
        val expiresAt = now() + (AppConfig.cacheExpiryHours * 3_600_000L)
        connection().use { conn ->
            conn.prepareStatement(
                """
                INSERT INTO safety_decisions (
                    decision_id, segment_id, route_id, safety_status, confidence, explanation,
                    keywords, crime_types, sources_count, model_used, reasoning_content,
                    created_at, expires_at
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """.trimIndent()
            ).use { stmt ->
                stmt.setString(1, UUID.randomUUID().toString())
                stmt.setString(2, segmentId)
                stmt.setString(3, routeId)
                stmt.setString(4, result.safetyStatus.name)
                stmt.setFloat(5, result.confidence)
                stmt.setString(6, result.explanation)
                stmt.setString(7, JsonSupport.mapper.writeValueAsString(result.keywords))
                stmt.setString(8, JsonSupport.mapper.writeValueAsString(result.crimeTypes))
                stmt.setInt(9, result.sourcesCount)
                stmt.setString(10, modelUsed)
                stmt.setString(11, reasoningContent)
                stmt.setLong(12, now())
                stmt.setLong(13, expiresAt)
                stmt.executeUpdate()
            }
        }
    }

    fun saveSummary(
        segmentId: String,
        rawContent: String,
        summaryText: String,
        keywords: List<String>,
        crimeTypes: List<String>,
        severityHint: String?,
        modelUsed: String
    ) {
        connection().use { conn ->
            conn.prepareStatement(
                """
                INSERT INTO summaries (
                    summary_id, segment_id, report_id, raw_content, summary_text,
                    keywords, crime_types, severity_hint, model_used, created_at
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """.trimIndent()
            ).use { stmt ->
                stmt.setString(1, UUID.randomUUID().toString())
                stmt.setString(2, segmentId)
                stmt.setString(3, null)
                stmt.setString(4, rawContent)
                stmt.setString(5, summaryText)
                stmt.setString(6, JsonSupport.mapper.writeValueAsString(keywords))
                stmt.setString(7, JsonSupport.mapper.writeValueAsString(crimeTypes))
                stmt.setString(8, severityHint)
                stmt.setString(9, modelUsed)
                stmt.setLong(10, now())
                stmt.executeUpdate()
            }
        }
    }

    fun latestDecision(segmentId: String): SegmentResult? {
        connection().use { conn ->
            conn.prepareStatement(
                """
                SELECT *
                FROM safety_decisions
                WHERE segment_id = ? AND expires_at > ?
                ORDER BY created_at DESC
                LIMIT 1
                """.trimIndent()
            ).use { stmt ->
                stmt.setString(1, segmentId)
                stmt.setLong(2, now())
                stmt.executeQuery().use { resultSet ->
                    if (!resultSet.next()) {
                        return null
                    }

                    return rowToSegmentResult(resultSet)
                }
            }
        }
    }

    fun latestDecisionRow(segmentId: String): CachedDecisionRow? {
        connection().use { conn ->
            conn.prepareStatement(
                """
                SELECT *
                FROM safety_decisions
                WHERE segment_id = ? AND expires_at > ?
                ORDER BY created_at DESC
                LIMIT 1
                """.trimIndent()
            ).use { stmt ->
                stmt.setString(1, segmentId)
                stmt.setLong(2, now())
                stmt.executeQuery().use { resultSet ->
                    if (!resultSet.next()) {
                        return null
                    }

                    return CachedDecisionRow(
                        segmentId = resultSet.getString("segment_id"),
                        routeId = resultSet.getString("route_id"),
                        safetyStatus = SafetyStatus.valueOf(resultSet.getString("safety_status") ?: "UNKNOWN"),
                        confidence = resultSet.getFloat("confidence"),
                        explanation = resultSet.getString("explanation") ?: "",
                        keywords = readStringList(resultSet.getString("keywords")),
                        crimeTypes = readStringList(resultSet.getString("crime_types")),
                        sourcesCount = resultSet.getInt("sources_count"),
                        modelUsed = resultSet.getString("model_used") ?: "deepseek-v3.2",
                        reasoningContent = resultSet.getString("reasoning_content"),
                        createdAt = resultSet.getLong("created_at"),
                        expiresAt = resultSet.getLong("expires_at")
                    )
                }
            }
        }
    }

    fun latestDecisions(segmentIds: List<String>): List<SegmentResult> {
        val results = mutableListOf<SegmentResult>()
        segmentIds.forEach { segmentId ->
            latestDecision(segmentId)?.let { results.add(it) }
        }
        return results
    }

    private fun createSchema(conn: Connection) {
        conn.createStatement().use { stmt ->
            stmt.executeUpdate(
                """
                CREATE TABLE IF NOT EXISTS users (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    username TEXT UNIQUE NOT NULL,
                    password_hash TEXT NOT NULL,
                    created_at INTEGER NOT NULL
                )
                """.trimIndent()
            )
            stmt.executeUpdate(
                """
                CREATE TABLE IF NOT EXISTS contacts (
                    id TEXT PRIMARY KEY,
                    user_id INTEGER NOT NULL,
                    name TEXT NOT NULL,
                    phone TEXT DEFAULT '',
                    email TEXT DEFAULT '',
                    created_at INTEGER NOT NULL,
                    FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
                )
                """.trimIndent()
            )
            stmt.executeUpdate(
                """
                CREATE TABLE IF NOT EXISTS sessions (
                    token TEXT PRIMARY KEY,
                    user_id INTEGER NOT NULL,
                    expires_at INTEGER NOT NULL,
                    FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
                )
                """.trimIndent()
            )
            stmt.executeUpdate(
                """
                CREATE TABLE IF NOT EXISTS summaries (
                    summary_id TEXT PRIMARY KEY,
                    segment_id TEXT NOT NULL,
                    report_id TEXT,
                    raw_content TEXT,
                    summary_text TEXT,
                    keywords TEXT,
                    crime_types TEXT,
                    severity_hint TEXT,
                    model_used TEXT,
                    created_at INTEGER NOT NULL
                )
                """.trimIndent()
            )
            stmt.executeUpdate(
                """
                CREATE TABLE IF NOT EXISTS safety_decisions (
                    decision_id TEXT PRIMARY KEY,
                    segment_id TEXT NOT NULL,
                    route_id TEXT,
                    safety_status TEXT NOT NULL,
                    confidence REAL NOT NULL,
                    explanation TEXT NOT NULL,
                    keywords TEXT,
                    crime_types TEXT,
                    sources_count INTEGER NOT NULL DEFAULT 0,
                    model_used TEXT NOT NULL,
                    reasoning_content TEXT,
                    created_at INTEGER NOT NULL,
                    expires_at INTEGER NOT NULL
                )
                """.trimIndent()
            )
            stmt.executeUpdate("CREATE INDEX IF NOT EXISTS idx_sessions_expires_at ON sessions(expires_at)")
            stmt.executeUpdate("CREATE INDEX IF NOT EXISTS idx_safety_decisions_segment_id ON safety_decisions(segment_id)")
            stmt.executeUpdate("CREATE INDEX IF NOT EXISTS idx_safety_decisions_expires_at ON safety_decisions(expires_at)")
            stmt.executeUpdate("CREATE INDEX IF NOT EXISTS idx_contacts_user_id ON contacts(user_id)")
        }
    }

    private fun rowToSegmentResult(resultSet: java.sql.ResultSet): SegmentResult {
        return SegmentResult(
            segmentId = resultSet.getString("segment_id") ?: "unknown",
            safetyStatus = runCatching {
                SafetyStatus.valueOf(resultSet.getString("safety_status") ?: "UNKNOWN")
            }.getOrDefault(SafetyStatus.UNKNOWN),
            confidence = resultSet.getFloat("confidence"),
            summary = resultSet.getString("explanation")?.take(200) ?: "",
            keywords = readStringList(resultSet.getString("keywords")),
            crimeTypes = readStringList(resultSet.getString("crime_types")),
            explanation = resultSet.getString("explanation") ?: "",
            sourcesCount = resultSet.getInt("sources_count")
        )
    }

    private fun createSession(conn: Connection, userId: Int): String {
        val token = Base64.getUrlEncoder().withoutPadding().encodeToString(randomBytes(32))
        val expiresAt = now() + 30L * 24L * 60L * 60L * 1000L
        conn.prepareStatement("INSERT INTO sessions (token, user_id, expires_at) VALUES (?, ?, ?)").use { stmt ->
            stmt.setString(1, token)
            stmt.setInt(2, userId)
            stmt.setLong(3, expiresAt)
            stmt.executeUpdate()
        }
        return token
    }

    private fun connection(): Connection {
        val connection = DriverManager.getConnection(jdbcUrl)
        connection.createStatement().use { stmt ->
            stmt.execute("PRAGMA foreign_keys = ON")
            stmt.execute("PRAGMA journal_mode = WAL")
            stmt.execute("PRAGMA busy_timeout = 5000")
        }
        return connection
    }

    private fun normalizeUsername(username: String): String = username.trim().lowercase()

    private fun hashPassword(password: String): String {
        val salt = randomBytes(16)
        val spec = PBEKeySpec(password.toCharArray(), salt, PASSWORD_ITERATIONS, PASSWORD_KEY_LENGTH)
        val key = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        spec.clearPassword()
        return "${salt.toHex()}:${key.toHex()}"
    }

    private fun verifyPassword(password: String, stored: String): Boolean {
        val pieces = stored.split(":")
        if (pieces.size != 2) {
            return false
        }

        return runCatching {
            val salt = pieces[0].hexToBytes()
            val expected = pieces[1].hexToBytes()
            val spec = PBEKeySpec(password.toCharArray(), salt, PASSWORD_ITERATIONS, expected.size * 8)
            val actual = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
            spec.clearPassword()
            MessageDigest.isEqual(expected, actual)
        }.getOrDefault(false)
    }

    private fun readStringList(json: String?): List<String> {
        if (json.isNullOrBlank()) {
            return emptyList()
        }
        return runCatching {
            JsonSupport.mapper.readValue(json, stringListType)
        }.getOrDefault(emptyList())
    }

    private fun randomBytes(length: Int): ByteArray {
        return ByteArray(length).also { secureRandom.nextBytes(it) }
    }

    private fun ByteArray.toHex(): String = joinToString("") { byte -> "%02x".format(byte) }

    private fun String.hexToBytes(): ByteArray {
        val cleaned = trim()
        val result = ByteArray(cleaned.length / 2)
        var index = 0
        while (index < cleaned.length) {
            result[index / 2] = cleaned.substring(index, index + 2).toInt(16).toByte()
            index += 2
        }
        return result
    }

    private fun now(): Long = Instant.now().toEpochMilli()
}
