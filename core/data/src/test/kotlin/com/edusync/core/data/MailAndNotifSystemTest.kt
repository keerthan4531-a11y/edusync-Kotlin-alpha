package com.edusync.core.data

import com.edusync.core.data.remote.AttachmentRemoteApi
import com.edusync.core.data.remote.AuthTokens
import com.edusync.core.data.remote.E2eeCrypto
import com.edusync.core.data.remote.EduSyncApiClient
import com.edusync.core.data.remote.MiniJson
import com.edusync.core.data.remote.ParsedAttachment
import com.edusync.core.model.MailFolder
import com.edusync.core.model.NotificationItem
import com.edusync.core.model.UserRole
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.net.InetSocketAddress
import java.util.concurrent.CopyOnWriteArrayList

/**
 * End-to-end tests against a real local HTTP server validating the full
 * Mail, E2EE, Notification, and Faculty classroom -> Student alert flow.
 */
class MailAndNotifSystemTest {

    private lateinit var server: HttpServer
    private lateinit var originalBaseUrl: String
    private var originalMailSnapshot: String = ""
    private var originalSessionSnapshot: String = ""
    private val recordedRequests = CopyOnWriteArrayList<RecordedReq>()

    private data class RecordedReq(val method: String, val path: String, val body: String)

    @Volatile
    private var notifResponseJson: String = """{"success":true,"data":[],"error":null}"""

    @Volatile
    private var mailSendStatus: Int = 201

    @Volatile
    private var mailSendResponse: String = """{"success":true,"data":{"_id":"m-101"},"error":null}"""

    @Volatile
    private var mailsResponseJson: String = """{"success":true,"data":[],"error":null}"""

    @Volatile
    private var publicKeyMap: Map<String, String> = emptyMap()

    @Volatile
    private var storedBlobBytes: ByteArray = ByteArray(0)

    @Volatile
    private var storedBlobType: String = "application/pdf"

    @Volatile
    private var storedBlobName: String = "report.pdf"

    @Before
    fun setUp() {
        recordedRequests.clear()
        originalBaseUrl = EduSyncApiClient.baseUrl
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { ex -> handle(ex) }
        server.start()
        EduSyncApiClient.baseUrl = "http://127.0.0.1:${server.address.port}"
        originalSessionSnapshot = SessionRepository.serializeState()
        originalMailSnapshot = MailAndNotifRepository.serializeState()
        EduSyncApiClient.attachTokenCallbacks(
            AuthTokens(
                accessToken = "header.eyJzdWIiOiJmYWMtMSIsImVtYWlsIjoiZmFjQGVkdS5lZHUiLCJyb2xlIjoiRkFDVUxUWSJ9.sig",
                refreshToken = "r"
            )
        ) {}
        SessionRepository.attachStore(load = { null }, save = {})
        SessionRepository.signInAs(UserRole.FACULTY, "fac@edu.edu")
        FacultyRepository.attachStore(load = { null }, save = {})
        MailAndNotifRepository.attachStore(load = { null }, save = {})
        MailAndNotifRepository.clearMockDataForLiveSession()
    }

    @After
    fun tearDown() {
        server.stop(0)
        EduSyncApiClient.baseUrl = originalBaseUrl
        EduSyncApiClient.attachTokenCallbacks(null) {}
        if (originalMailSnapshot.isNotBlank()) {
            MailAndNotifRepository.restoreState(originalMailSnapshot)
        }
        if (originalSessionSnapshot.isNotBlank()) {
            SessionRepository.attachStore(load = { originalSessionSnapshot }, save = {})
        }
        SessionRepository.signOut()
    }

    private fun handle(ex: HttpExchange) {
        val method = ex.requestMethod
        val uri = ex.requestURI
        val path = uri.path + (uri.rawQuery?.let { "?$it" } ?: "")
        if (method == "POST" && uri.path == "/api/files/upload") {
            storedBlobBytes = ex.requestBody.use { it.readBytes() }
            storedBlobType = ex.requestHeaders.getFirst("Content-Type") ?: "application/octet-stream"
            storedBlobName = uri.rawQuery?.substringAfter("filename=")?.substringBefore("&")
                ?.let { java.net.URLDecoder.decode(it, "UTF-8") }.orEmpty().ifBlank { "file.bin" }
            recordedRequests.add(RecordedReq(method, path, "<${storedBlobBytes.size} bytes>"))
            val resp = """{"success":true,"data":{"file_id":"att-mock-1","filename":"$storedBlobName","content_type":"$storedBlobType","size_bytes":${storedBlobBytes.size},"download_path":"/api/files/att-mock-1/content"},"error":null}"""
            val bytes = resp.toByteArray(Charsets.UTF_8)
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.sendResponseHeaders(201, bytes.size.toLong())
            ex.responseBody.use { it.write(bytes) }
            return
        }
        if (method == "GET" && uri.path == "/api/files/att-mock-1/content") {
            recordedRequests.add(RecordedReq(method, path, ""))
            ex.responseHeaders.add("Content-Type", storedBlobType)
            ex.responseHeaders.add("Content-Disposition", """inline; filename="$storedBlobName"""")
            ex.sendResponseHeaders(200, storedBlobBytes.size.toLong())
            ex.responseBody.use { it.write(storedBlobBytes) }
            return
        }
        val body = ex.requestBody.bufferedReader(Charsets.UTF_8).use { it.readText() }
        recordedRequests.add(RecordedReq(method, path, body))

        val (status, resp) = when {
            method == "POST" && uri.path == "/api/faculty/classrooms" -> 201 to
                """{"success":true,"data":{"id":"cls-real-42","name":"Algorithms","subject":"CS","code":"ALG42X","description":"Trees & Graphs","student_count":0},"error":null}"""
            method == "GET" && uri.path == "/api/faculty/classrooms" -> 200 to
                """{"success":true,"data":[{"id":"cls-real-42","name":"Algorithms","subject":"CS","code":"ALG42X","description":"Trees & Graphs","student_count":1,"assignment_count":1}],"error":null}"""
            method == "GET" && uri.path == "/api/faculty/classrooms/cls-real-42/students" -> 200 to
                """{"success":true,"data":[{"id":"stu-7","name":"Aarav","email":"stu@edu.edu","department":"CS"}],"error":null}"""
            method == "GET" && uri.path == "/api/faculty/grading/queue" -> 200 to
                """{"success":true,"data":[],"error":null}"""
            method == "POST" && uri.path == "/api/faculty/classrooms/cls-real-42/invite" -> 201 to
                """{"success":true,"data":{"_id":"inv-1"},"error":null}"""
            method == "POST" && uri.path == "/api/faculty/classrooms/cls-real-42/announcements" -> 201 to
                """{"success":true,"data":{"_id":"ann-1"},"error":null}"""
            method == "POST" && uri.path == "/api/faculty/classrooms/cls-real-42/assignments" -> 201 to
                """{"success":true,"data":{"_id":"asg-1"},"error":null}"""
            method == "GET" && uri.path == "/api/notifications" -> 200 to notifResponseJson
            method == "POST" && uri.path.startsWith("/api/notifications/") -> 200 to
                """{"success":true,"data":{"message":"ok"},"error":null}"""
            method == "GET" && uri.path == "/api/mail" -> 200 to mailsResponseJson
            method == "POST" && uri.path == "/api/mail/send" -> mailSendStatus to mailSendResponse
            method == "GET" && uri.path == "/api/users/public-key" -> {
                val email = uri.rawQuery?.substringAfter("email=")?.let {
                    java.net.URLDecoder.decode(it, "UTF-8")
                }.orEmpty()
                val pk = publicKeyMap[email]
                val pkJson = if (pk == null) "null" else "\"$pk\""
                200 to """{"success":true,"data":{"email":"$email","public_key":$pkJson},"error":null}"""
            }
            else -> 404 to """{"success":false,"data":null,"error":{"message":"Not found: $method ${uri.path}"}}"""
        }

        val bytes = resp.toByteArray(Charsets.UTF_8)
        ex.responseHeaders.add("Content-Type", "application/json")
        ex.sendResponseHeaders(status, bytes.size.toLong())
        ex.responseBody.use { it.write(bytes) }
    }

    @Test
    fun facultyClassroomCreationUsesRealServerIdForInviteAnnouncementAndAssignment() = runBlocking {
        val clsRes = FacultyRepository.createClassroomRemote("Algorithms", "CS", "Trees & Graphs")
        assertTrue("createClassroomRemote must succeed: ${clsRes.exceptionOrNull()}", clsRes.isSuccess)
        val created = clsRes.getOrThrow()
        assertEquals("cls-real-42", created.id)

        val invRes = FacultyRepository.inviteStudentRemote(created.id, "Aarav", "stu@edu.edu", "22CS001")
        assertTrue("inviteStudentRemote must succeed", invRes.isSuccess)

        val annRes = FacultyRepository.postAnnouncementRemote(created.id, "Dr. Priya", "Quiz tomorrow!")
        assertTrue("postAnnouncementRemote must succeed", annRes.isSuccess)

        val asgRes = FacultyRepository.createAssignmentRemote(created.id, "Lab 5 Graphs", "Dec 22", 100)
        assertTrue("createAssignmentRemote must succeed", asgRes.isSuccess)

        val paths = recordedRequests.map { "${it.method} ${it.path}" }
        assertTrue(paths.contains("POST /api/faculty/classrooms/cls-real-42/invite"))
        assertTrue(paths.contains("POST /api/faculty/classrooms/cls-real-42/announcements"))
        assertTrue(paths.contains("POST /api/faculty/classrooms/cls-real-42/assignments"))
        // Must NEVER send fake local fc_ IDs to the backend.
        assertFalse(paths.any { it.contains("fc_") })
        // Roster synced from backend.
        assertEquals(1, FacultyRepository.studentsFor("cls-real-42").size)
        assertEquals("stu@edu.edu", FacultyRepository.studentsFor("cls-real-42").first().email)
    }

    @Test
    fun notificationsSyncEmitsOnlyNewlyArrivedUnreadAlerts() = runBlocking {
        // Initial snapshot: 1 unread notification already on server (must NOT fire alert burst)
        notifResponseJson = """{"success":true,"data":[{"_id":"n-old","title":"Old","message":"Already there","kind":"SYSTEM","is_read":false,"created_at":"2026-12-20T05:00:00Z"}],"error":null}"""
        val firstSync = MailAndNotifRepository.syncFromBackend()
        assertTrue(firstSync.isSuccess)
        assertEquals(1, MailAndNotifRepository.notifications.value.size)

        val incomingDeferred = async {
            withTimeout(2_000L) {
                MailAndNotifRepository.incomingAlerts.first()
            }
        }

        // Second sync introduces a brand-new unread classroom assignment notification.
        notifResponseJson = """{"success":true,"data":[{"_id":"n-new","title":"New Classwork: Lab 5","message":"Dr. Priya posted an assignment","kind":"CLASSROOM","is_read":false,"created_at":"2026-12-20T06:00:00Z"},{"_id":"n-old","title":"Old","message":"Already there","kind":"SYSTEM","is_read":false,"created_at":"2026-12-20T05:00:00Z"}],"error":null}"""
        val secondSync = MailAndNotifRepository.syncFromBackend()
        assertTrue(secondSync.isSuccess)

        val alert: NotificationItem = incomingDeferred.await()
        assertEquals("n-new", alert.id)
        assertEquals("New Classwork: Lab 5", alert.title)
        assertEquals("CLASSROOM", alert.category)
        assertTrue(alert.isNew)
    }

    @Test
    fun mailSendSurfacesRealServerErrorAndSupportsE2eeRoundtripForBothParties() = runBlocking {
        // 1. Server returns 404 recipient not found -> sendMailRemote MUST fail cleanly (never lie!)
        mailSendStatus = 404
        mailSendResponse = """{"success":false,"data":null,"error":{"message":"Recipient email not found"}}"""
        val failRes = MailAndNotifRepository.sendMailRemote("nobody@edu.edu", "Hi", "Test body")
        assertTrue("sendMailRemote must propagate HTTP 404", failRes.isFailure)
        assertTrue(failRes.exceptionOrNull()?.message?.contains("Recipient email not found") == true)

        // 2. E2EE roundtrip: both sender AND recipient can decrypt the exact plaintext!
        val senderKeys = E2eeCrypto.generateKeyPair()
        val recipientKeys = E2eeCrypto.generateKeyPair()
        E2eeCrypto.attachOrGenerateKeys(load = { senderKeys }, save = {})
        publicKeyMap = mapOf(
            "stu@edu.edu" to recipientKeys.publicKeyB64,
            "fac@edu.edu" to senderKeys.publicKeyB64
        )
        val env = E2eeCrypto.encryptFor(recipientKeys.publicKeyB64, "Secret exam feedback")
        assertNotNull(env)

        // Recipient decrypts with sender pub key
        E2eeCrypto.attachOrGenerateKeys(load = { recipientKeys }, save = {})
        assertEquals(
            "Secret exam feedback",
            E2eeCrypto.decryptFrom(env!!.senderPublicKeyB64, env.ciphertextB64, env.ivB64)
        )

        // Sender decrypts their own SENT encrypted mail via recipient pub key
        E2eeCrypto.attachOrGenerateKeys(load = { senderKeys }, save = {})
        mailsResponseJson = """{"success":true,"data":[{"_id":"m-e2ee","sender_id":"fac-1","sender_name":"Dr. Priya","sender_email":"fac@edu.edu","recipient_id":"stu-7","recipient_name":"Aarav","recipient_email":"stu@edu.edu","subject":"Lab Grade","body":"${env.ciphertextB64}","encrypted":true,"iv":"${env.ivB64}","sender_pub_key":"${env.senderPublicKeyB64}","read_by_recipient":false,"starred_by":[],"trashed_by":[],"created_at":"2026-12-20T06:00:00Z"}],"error":null}"""
        val fetched = EduSyncApiClient.fetchMails("fac-1").getOrThrow()
        assertEquals(1, fetched.size)
        assertEquals("Secret exam feedback", fetched.first().body)

        // Verify MiniJson doesn't hang on stray invalid token
        assertEquals(null, MiniJson.parseValue("@invalid"))
    }

    @Test
    fun attachmentUploadDownloadRoundtripAndTagParserWork() = runBlocking {
        val sampleBytes = "EduSync PDF Test Bytes 12345".toByteArray(Charsets.UTF_8)
        val up = AttachmentRemoteApi.uploadAttachment("lab5_report.pdf", "application/pdf", sampleBytes)
        assertTrue("Upload should succeed: ${up.exceptionOrNull()}", up.isSuccess)
        val meta = up.getOrThrow()
        assertEquals("att-mock-1", meta.fileId)

        val tag = AttachmentRemoteApi.encodeAttachmentTag(meta.fileId, meta.filename, meta.contentType)
        val combined = "$tag\nHere is my completed lab report."
        val parsed = AttachmentRemoteApi.parseAttachmentFromContent(combined)
        assertTrue(parsed is ParsedAttachment.RemoteFile)
        val remote = parsed as ParsedAttachment.RemoteFile
        assertEquals("att-mock-1", remote.fileId)
        assertEquals("lab5_report.pdf", remote.filename)
        assertEquals("Here is my completed lab report.", AttachmentRemoteApi.stripAttachmentTag(combined))

        // Legacy name-only format recognized gracefully
        val legacy = AttachmentRemoteApi.parseAttachmentFromContent("[Attached Document: old.docx]\nNotes")
        assertTrue(legacy is ParsedAttachment.LegacyNameOnly)
        assertEquals("old.docx", (legacy as ParsedAttachment.LegacyNameOnly).filename)

        val dl = AttachmentRemoteApi.downloadAttachment(remote.fileId, remote.filename, remote.contentType)
        assertTrue("Download should succeed: ${dl.exceptionOrNull()}", dl.isSuccess)
        assertTrue(sampleBytes.contentEquals(dl.getOrThrow().bytes))
        assertEquals("lab5_report.pdf", dl.getOrThrow().filename)

        // Instant WS alert prepend deduplicates duplicate IDs
        val rtDeferred = async(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) {
            withTimeout(2_000L) { MailAndNotifRepository.incomingAlerts.first() }
        }
        val rtItem = NotificationItem("rt-1", "New Grade", "Scored 95/100", "Just now", "CLASSROOM", true)
        MailAndNotifRepository.prependRealtimeAlert(rtItem)
        MailAndNotifRepository.prependRealtimeAlert(rtItem) // duplicate ignored
        assertEquals("rt-1", rtDeferred.await().id)
        assertEquals(1, MailAndNotifRepository.notifications.value.count { it.id == "rt-1" })
    }
}
