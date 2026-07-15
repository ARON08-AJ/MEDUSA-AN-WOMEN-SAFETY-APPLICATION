package com.womensafety.eps.backend

import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule
import com.fasterxml.jackson.databind.DeserializationFeature
import com.fasterxml.jackson.databind.SerializationFeature
import com.fasterxml.jackson.databind.PropertyNamingStrategies
import com.womensafety.eps.backend.service.AnalysisService
import com.womensafety.eps.backend.service.GeoSearchService
import com.womensafety.eps.backend.service.SosEmailService
import io.ktor.serialization.jackson.jackson
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.call
import io.ktor.server.application.install
import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty
import io.ktor.server.plugins.compression.Compression
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.plugins.cors.routing.CORS
import io.ktor.server.plugins.statuspages.StatusPages
import io.ktor.server.request.receive
import io.ktor.server.request.receiveText
import io.ktor.server.request.httpMethod
import io.ktor.server.request.uri
import io.ktor.server.response.respond
import io.ktor.server.response.respondText
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import io.ktor.server.http.content.default
import io.ktor.server.http.content.staticFiles
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths

fun main() {
    embeddedServer(Netty, port = AppConfig.port, module = Application::module)
        .start(wait = true)
}

fun Application.module() {
    DatabaseManager.initialize()

    install(io.ktor.server.plugins.defaultheaders.DefaultHeaders)
    install(Compression)
    install(CORS) {
        anyHost()
        allowHeader(HttpHeaders.ContentType)
        allowHeader(HttpHeaders.Authorization)
        allowMethod(HttpMethod.Get)
        allowMethod(HttpMethod.Post)
        allowMethod(HttpMethod.Delete)
        allowMethod(HttpMethod.Options)
        allowNonSimpleContentTypes = true
    }
    install(ContentNegotiation) {
        jackson {
            registerModule(JavaTimeModule())
            configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false)
            configure(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS, false)
            setPropertyNamingStrategy(PropertyNamingStrategies.SNAKE_CASE)
        }
    }
    install(StatusPages) {
        exception<AuthenticationRequiredException> { call, cause ->
            call.respond(HttpStatusCode.Unauthorized, mapOf("error" to (cause.message ?: "Not authenticated")))
        }
        exception<DuplicateUsernameException> { call, cause ->
            call.respond(HttpStatusCode.Conflict, mapOf("error" to (cause.message ?: "Username already taken")))
        }
        exception<IllegalArgumentException> { call, cause ->
            call.respond(HttpStatusCode.BadRequest, mapOf("error" to (cause.message ?: "Invalid request")))
        }
        exception<Throwable> { call, cause ->
            call.application.environment.log.error("Unhandled backend error", cause)
            if (!call.response.isCommitted) {
                call.respond(
                    HttpStatusCode.InternalServerError,
                    mapOf("error" to (cause.message ?: "Internal server error"))
                )
            }
        }
    }

    routing {
        get("/health") {
            call.respond(mapOf("status" to "healthy"))
        }

        route("/api/${AppConfig.apiVersion}") {
            get("/health") {
                call.respond(
                    HealthResponse(
                        status = "healthy",
                        database = if (DatabaseManager.testConnection()) "connected" else "disconnected",
                        aiService = if (AppConfig.nvidiaApiKey.isNotBlank()) "available" else "unconfigured"
                    )
                )
            }

            post("/home-feed") {
                val request = call.receive<HomeFeedRequest>()
                call.respond(AnalysisService.homeFeed(request))
            }

            get("/geocode") {
                handleGeocode(call)
            }

            post("/analyze-route") {
                val request = call.receive<RouteAnalysisRequest>()
                call.respond(AnalysisService.analyzeRoute(request))
            }

            post("/scrape-route") {
                val request = call.receive<RouteAnalysisRequest>()
                call.respond(AnalysisService.scrapeRoute(request))
            }

            post("/get-cached-analysis") {
                val request = call.receive<CachedAnalysisRequest>()
                call.respond(AnalysisService.getCachedAnalysis(request.segmentIds))
            }

            post("/submit-local-summary") {
                val request = call.receive<LocalSummarySubmission>()
                call.respond(AnalysisService.submitLocalSummary(request))
            }
        }

        route("/api") {
            post("/auth/register") {
                val request = call.receive<AuthRequest>()
                val response = DatabaseManager.registerUser(request.username, request.password)
                call.respond(HttpStatusCode.Created, response)
            }

            post("/auth/login") {
                val request = call.receive<AuthRequest>()
                val response = DatabaseManager.loginUser(request.username, request.password)
                call.respond(response)
            }

            post("/auth/logout") {
                tokenFromHeader(call)?.let { DatabaseManager.logout(it) }
                call.respond(mapOf("ok" to true))
            }

            get("/auth/me") {
                val user = requireUser(call)
                call.respond(user)
            }

            get("/contacts") {
                val user = requireUser(call)
                call.respond(DatabaseManager.listContacts(user.id))
            }

            post("/contacts") {
                val user = requireUser(call)
                val request = call.receive<ContactRequest>()
                val contact = DatabaseManager.addContact(user.id, request)
                call.respond(HttpStatusCode.Created, contact)
            }

            delete("/contacts/{id}") {
                val user = requireUser(call)
                val contactId = call.parameters["id"]?.trim().orEmpty()
                if (contactId.isBlank()) {
                    throw IllegalArgumentException("Missing contact id")
                }
                DatabaseManager.deleteContact(user.id, contactId)
                call.respond(mapOf("ok" to true))
            }

            post("/sos/email") {
                val request = call.receive<SosEmailRequest>()
                call.respond(SosEmailService.sendEmail(request))
            }

            get("/search") {
                val query = call.parameters["q"]?.trim().orEmpty()
                if (query.isBlank()) {
                    throw IllegalArgumentException("Missing 'q' parameter")
                }
                call.respond(GeoSearchService.search(query))
            }

            get("/geocode") {
                handleGeocode(call)
            }

            get("/reverse-geocode") {
                val lat = call.parameters["lat"]?.toDoubleOrNull()
                val lng = call.parameters["lng"]?.toDoubleOrNull()
                if (lat == null || lng == null) {
                    throw IllegalArgumentException("Missing coordinates")
                }
                call.respond(GeoSearchService.reverseGeocode(lat, lng))
            }

            get("/places") {
                val lat = call.parameters["lat"]?.toDoubleOrNull()
                val lng = call.parameters["lng"]?.toDoubleOrNull()
                val radius = call.parameters["radius"]?.toIntOrNull() ?: 1000
                if (lat == null || lng == null) {
                    throw IllegalArgumentException("Missing coordinates")
                }
                call.respond(GeoSearchService.nearbyPois(lat, lng, radius))
            }

            post("/places-bulk") {
                val request = call.receive<PlacesBulkRequest>()
                if (request.coords.isEmpty()) {
                    throw IllegalArgumentException("Missing coordinates")
                }
                call.respond(GeoSearchService.placesBulk(request.coords))
            }

            post("/analyze") {
                val request = call.receive<AnalyzeRequest>()
                call.respond(AnalysisService.analyzeWebRequest(request))
            }

            get("/ors") {
                proxyOrs(call)
            }

            post("/ors") {
                proxyOrs(call)
            }

            route("/ors/{...}") {
                get {
                    proxyOrs(call)
                }
                post {
                    proxyOrs(call)
                }
            }
        }

        val websiteDir = resolveWebsiteDir()
        if (websiteDir != null) {
            staticFiles("/", websiteDir.toFile()) {
                default("index.html")
            }
        } else {
            get("/") {
                call.respond(
                    mapOf(
                        "message" to "Women Safety EPS Backend API",
                        "version" to AppConfig.apiVersion,
                        "status" to "running"
                    )
                )
            }
        }
    }
}

private suspend fun handleGeocode(call: ApplicationCall) {
    val query = call.parameters["q"]?.trim().orEmpty()
    if (query.isBlank()) {
        throw IllegalArgumentException("Missing query parameter")
    }

    val limit = call.parameters["limit"]?.toIntOrNull() ?: 5
    try {
        call.respond(GeoSearchService.geocodePlaces(query, limit))
    } catch (error: IllegalStateException) {
        call.respond(HttpStatusCode.BadGateway, mapOf("error" to (error.message ?: "Geocoding service unavailable")))
    }
}

private suspend fun proxyOrs(call: ApplicationCall) {
    try {
        val body = if (call.request.httpMethod == HttpMethod.Post) call.receiveText() else null
        val (statusCode, responseBody) = GeoSearchService.proxyOrs(call.request.uri, call.request.httpMethod.value, body)
        call.respondText(
            text = responseBody,
            contentType = ContentType.Application.Json,
            status = HttpStatusCode.fromValue(statusCode)
        )
    } catch (error: Exception) {
        call.respond(
            HttpStatusCode.InternalServerError,
            mapOf("error" to (error.message ?: "Proxy failed"))
        )
    }
}

private fun tokenFromHeader(call: ApplicationCall): String? {
    return call.request.headers[HttpHeaders.Authorization]
        ?.removePrefix("Bearer ")
        ?.trim()
        ?.takeIf { it.isNotBlank() }
}

private fun requireUser(call: ApplicationCall): UserInfo {
    val token = tokenFromHeader(call) ?: throw AuthenticationRequiredException()
    return DatabaseManager.currentUser(token) ?: throw AuthenticationRequiredException()
}

private fun resolveWebsiteDir(): Path? {
    val candidates = buildList {
        AppConfig.websiteDir?.takeIf { it.isNotBlank() }?.let { add(Paths.get(it)) }
        add(Paths.get("website"))
        add(Paths.get("..", "website"))
        add(Paths.get("..", "..", "website"))
        add(Paths.get("..", "..", "..", "website"))
        add(Paths.get("..", "..", "..", "..", "website"))
        add(Paths.get("..", "..", "..", "..", "..", "website"))
    }

    return candidates
        .map { it.toAbsolutePath().normalize() }
        .firstOrNull { Files.isRegularFile(it.resolve("index.html")) }
}

class AuthenticationRequiredException(message: String = "Not authenticated") : RuntimeException(message)
