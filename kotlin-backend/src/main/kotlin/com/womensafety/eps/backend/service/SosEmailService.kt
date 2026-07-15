package com.womensafety.eps.backend.service

import com.womensafety.eps.backend.AppConfig
import com.womensafety.eps.backend.EmailError
import com.womensafety.eps.backend.SosEmailRequest
import com.womensafety.eps.backend.SosEmailResponse
import com.womensafety.eps.backend.support.HttpSupport
import org.slf4j.LoggerFactory
import java.time.Duration
import java.time.Instant

object SosEmailService {
    private val logger = LoggerFactory.getLogger(SosEmailService::class.java)

    suspend fun sendEmail(request: SosEmailRequest): SosEmailResponse {
        val recipients = request.contacts.mapNotNull { contact ->
            contact.email.trim().takeIf { it.isNotBlank() }?.let { email -> contact.copy(email = email) }
        }

        if (recipients.isEmpty()) {
            return SosEmailResponse(sent = 0, emails = emptyList(), errors = emptyList())
        }

        val nearbyPois = if (request.lat != null && request.lng != null) {
            runCatching { GeoSearchService.nearbyPois(request.lat, request.lng) }.getOrDefault(com.womensafety.eps.backend.NearbyPoisResponse())
        } else {
            com.womensafety.eps.backend.NearbyPoisResponse()
        }

        val htmlBody = buildHtmlBody(request, nearbyPois)
        val sentEmails = mutableListOf<String>()
        val errors = mutableListOf<EmailError>()

        recipients.forEach { contact ->
            val (ok, error) = sendMailjetEmail(
                toEmail = contact.email,
                toName = contact.name.ifBlank { contact.email },
                subject = "🚨 EMERGENCY SOS — ${request.locationName} — ${currentLabel()}",
                html = htmlBody
            )
            if (ok) {
                sentEmails.add(contact.email)
            } else {
                errors.add(EmailError(email = contact.email, error = error ?: "Unknown error"))
            }
        }

        return SosEmailResponse(sent = sentEmails.size, emails = sentEmails, errors = errors)
    }

    private suspend fun sendMailjetEmail(
        toEmail: String,
        toName: String,
        subject: String,
        html: String
    ): Pair<Boolean, String?> {
        if (AppConfig.mailjetApiKey.isBlank() || AppConfig.mailjetSecretKey.isBlank()) {
            logger.warn("Mailjet credentials are not configured")
            return false to "Mailjet credentials are not configured"
        }

        val payload = mapOf(
            "Messages" to listOf(
                mapOf(
                    "From" to mapOf(
                        "Email" to AppConfig.mailjetFromEmail,
                        "Name" to AppConfig.mailjetFromName
                    ),
                    "To" to listOf(
                        mapOf(
                            "Email" to toEmail,
                            "Name" to toName
                        )
                    ),
                    "Subject" to subject,
                    "TextPart" to "EMERGENCY SOS ALERT! Please open this email in an HTML-capable client for live location and emergency contacts.",
                    "HTMLPart" to html
                )
            )
        )

        val auth = java.util.Base64.getEncoder().encodeToString("${AppConfig.mailjetApiKey}:${AppConfig.mailjetSecretKey}".toByteArray())
        val response = HttpSupport.requestText(
            uri = "https://api.mailjet.com/v3.1/send",
            method = "POST",
            body = com.womensafety.eps.backend.JsonSupport.mapper.writeValueAsString(payload),
            headers = mapOf(
                "Content-Type" to "application/json",
                "Authorization" to "Basic $auth"
            )
        )

        return if (response.statusCode() in 200..299) {
            true to null
        } else {
            logger.warn("Mailjet returned status {}", response.statusCode())
            false to response.body().take(250)
        }
    }

    private fun buildHtmlBody(request: SosEmailRequest, nearbyPois: com.womensafety.eps.backend.NearbyPoisResponse): String {
        val locationLabel = escapeHtml(request.locationName.ifBlank { "Unknown location" })
        val safetyStatus = escapeHtml(request.safetyStatus.ifBlank { "UNKNOWN" })
        val reason = escapeHtml(request.reason.ifBlank { "SOS triggered" })
        val mapsLink = if (request.lat != null && request.lng != null) {
            "https://www.google.com/maps?q=${request.lat},${request.lng}"
        } else {
            "#"
        }
        val offlineLabel = formatRelativeDuration(request.offlineSince)
        val journeyLabel = formatRelativeDuration(request.journeyStart)
        val paceLabel = request.avgPaceMinKm?.let { String.format("%.1f min/km", it) } ?: "Unavailable"
        val tripDistanceLabel = if (request.tripDistanceKm > 0) String.format("%.2f km", request.tripDistanceKm) else "Unavailable"

        val contactRows = request.contacts.joinToString("\n") { contact ->
            "<tr><td style=\"padding:6px 12px\">${escapeHtml(contact.name)}</td><td style=\"padding:6px 12px\">${escapeHtml(contact.phone.ifBlank { "—" })}</td><td style=\"padding:6px 12px\">${escapeHtml(contact.email.ifBlank { "—" })}</td></tr>"
        }.ifBlank {
            "<tr><td colspan=\"3\" style=\"padding:6px 12px;color:#94a3b8\">No contact details supplied</td></tr>"
        }

        val suspiciousList = if (request.suspiciousActivity.isNotEmpty()) {
            "<ul style=\"margin:0;padding-left:20px;color:#fbbf24\">${request.suspiciousActivity.joinToString("") { "<li style=\"margin-bottom:4px\">${escapeHtml(it)}</li>" }}</ul>"
        } else {
            "<p style=\"color:#94a3b8;margin:0\">No suspicious activity detected during the journey.</p>"
        }

        fun poiRows(items: List<com.womensafety.eps.backend.PoiEntry>): String {
            if (items.isEmpty()) {
                return "<tr><td colspan=\"3\" style=\"padding:6px 12px;color:#94a3b8\">None found nearby</td></tr>"
            }
            return items.take(5).joinToString("\n") { poi ->
                "<tr><td style=\"padding:4px 12px\">${escapeHtml(poi.name)}</td><td style=\"padding:4px 12px\">${poi.distanceM}m</td><td style=\"padding:4px 12px\">${escapeHtml(poi.phone.ifBlank { poi.website.ifBlank { "—" } })}</td></tr>"
            }
        }

        return """
            <!DOCTYPE html>
            <html>
            <head><meta charset="utf-8"><title>EMERGENCY SOS Alert</title></head>
            <body style="margin:0;padding:0;background:#0f172a;font-family:Segoe UI,Arial,sans-serif;color:#e2e8f0">
            <table width="100%" cellpadding="0" cellspacing="0" style="background:#0f172a">
            <tr><td align="center" style="padding:24px 16px">
            <table width="600" cellpadding="0" cellspacing="0" style="background:#1e2a3a;border-radius:16px;overflow:hidden;box-shadow:0 8px 32px rgba(0,0,0,0.5)">
              <tr><td style="background:linear-gradient(135deg,#dc2626,#7f1d1d);padding:28px 32px;text-align:center">
                <div style="font-size:48px;line-height:1">🚨</div>
                <h1 style="margin:12px 0 4px;color:white;font-size:28px;letter-spacing:1px">EMERGENCY SOS ALERT</h1>
                <p style="margin:0;color:#fca5a5;font-size:14px">Women Safety EPS — Automated Emergency Notification</p>
              </td></tr>
              <tr><td style="padding:24px 32px">
                <div style="background:#7f1d1d;border:1px solid #dc2626;border-radius:12px;padding:18px 22px;margin-bottom:24px">
                  <p style="margin:0;font-size:16px;font-weight:700;color:#fca5a5">⚠️ URGENT: A user of Women Safety EPS has triggered an emergency SOS.</p>
                  <p style="margin:8px 0 0;color:#fca5a5;font-size:14px">Trigger reason: <strong>$reason</strong></p>
                </div>

                <table width="100%" cellpadding="0" cellspacing="0" style="margin-bottom:24px">
                  <tr>
                    <td width="50%" style="padding:0 8px 16px 0">
                      <div style="background:#1e293b;border-radius:12px;padding:16px;border:1px solid #334155">
                        <div style="color:#94a3b8;font-size:11px;text-transform:uppercase;letter-spacing:1px;margin-bottom:6px">📍 Last Known Location</div>
                        <div style="font-size:16px;font-weight:700;color:white">$locationLabel</div>
                        <a href="$mapsLink" style="color:#818cf8;font-size:12px;text-decoration:none">📌 Open in Google Maps →</a>
                      </div>
                    </td>
                    <td width="50%" style="padding:0 0 16px 8px">
                      <div style="background:#1e293b;border-radius:12px;padding:16px;border:1px solid #334155">
                        <div style="color:#94a3b8;font-size:11px;text-transform:uppercase;letter-spacing:1px;margin-bottom:6px">🛡️ Area Safety Score</div>
                        <div style="font-size:16px;font-weight:700;color=${if (request.safetyStatus.equals("UNSAFE", true)) "#ef4444" else if (request.safetyStatus.equals("CAUTION", true)) "#f59e0b" else "#22c55e"}">$safetyStatus</div>
                        <div style="color:#64748b;font-size:12px">AI-analyzed segment safety</div>
                      </div>
                    </td>
                  </tr>
                  <tr>
                    <td style="padding:0 8px 16px 0">
                      <div style="background:#1e293b;border-radius:12px;padding:16px;border:1px solid #334155">
                        <div style="color:#94a3b8;font-size:11px;text-transform:uppercase;letter-spacing:1px;margin-bottom:6px">📴 Offline Since</div>
                        <div style="font-size:16px;font-weight:700;color:#fb923c">$offlineLabel</div>
                        <div style="color:#64748b;font-size:12px">Last seen: ${escapeHtml(request.offlineSince ?: "Unknown")}</div>
                      </div>
                    </td>
                    <td style="padding:0 0 16px 8px">
                      <div style="background:#1e293b;border-radius:12px;padding:16px;border:1px solid #334155">
                        <div style="color:#94a3b8;font-size:11px;text-transform:uppercase;letter-spacing:1px;margin-bottom:6px">🚶 Journey Stats</div>
                        <div style="font-size:14px;color:white">Distance: <strong>$tripDistanceLabel</strong></div>
                        <div style="font-size:14px;color:white">Duration: <strong>$journeyLabel</strong></div>
                        <div style="font-size:14px;color:white">Avg pace: <strong>$paceLabel</strong></div>
                      </div>
                    </td>
                  </tr>
                </table>

                <div style="margin-bottom:24px">
                  <h3 style="margin:0 0 12px;color:#a78bfa;font-size:16px">👥 Emergency Contacts Notified</h3>
                  <table width="100%" style="border-collapse:collapse;background:#1e293b;border-radius:8px;overflow:hidden">
                    <tr style="background:#312e81">
                      <th style="padding:8px 12px;text-align:left;color:#c4b5fd;font-size:12px">Name</th>
                      <th style="padding:8px 12px;text-align:left;color:#c4b5fd;font-size:12px">Phone</th>
                      <th style="padding:8px 12px;text-align:left;color:#c4b5fd;font-size:12px">Email</th>
                    </tr>
                    $contactRows
                  </table>
                </div>

                <div style="margin-bottom:24px;background:#1e293b;border:1px solid #78350f;border-radius:12px;padding:18px">
                  <h3 style="margin:0 0 10px;color:#fbbf24;font-size:15px">🔍 Suspicious Activity Detected</h3>
                  $suspiciousList
                </div>

                <div style="margin-bottom:24px">
                  <h3 style="margin:0 0 12px;color:#34d399;font-size:16px">📌 Nearby Places (Within 1km)</h3>
                  <table width="100%" style="border-collapse:collapse;background:#1e293b;border-radius:8px;overflow:hidden;font-size:13px">
                    <tr style="background:#064e3b"><th style="padding:8px 12px;text-align:left;color:#6ee7b7;font-size:12px">Place</th><th style="padding:8px 12px;text-align:left;color:#6ee7b7;font-size:12px">Distance</th><th style="padding:8px 12px;text-align:left;color:#6ee7b7;font-size:12px">Contact / Info</th></tr>
                    <tr><td colspan="3" style="padding:8px 12px;background:#1e293b;font-weight:700;color:#e2e8f0">🚔 Police / Emergency Services</td></tr>
                    ${poiRows(nearbyPois.police)}
                    <tr><td colspan="3" style="padding:8px 12px;background:#1e293b;font-weight:700;color:#e2e8f0">🏥 Hospitals / Medical</td></tr>
                    ${poiRows(nearbyPois.hospitals)}
                    <tr><td colspan="3" style="padding:8px 12px;background:#1e293b;font-weight:700;color:#e2e8f0">🍽️ Restaurants / Hotels</td></tr>
                    ${poiRows(nearbyPois.restaurants)}
                    <tr><td colspan="3" style="padding:8px 12px;background:#1e293b;font-weight:700;color:#e2e8f0">🏪 Nearby Shops</td></tr>
                    ${poiRows(nearbyPois.shops)}
                  </table>
                </div>

                <div style="text-align:center;margin:28px 0">
                  <a href="$mapsLink" style="display:inline-block;background:#dc2626;color:white;padding:14px 32px;border-radius:12px;text-decoration:none;font-weight:700;font-size:16px;margin:0 8px">📍 Open Live Location</a>
                  <a href="tel:100" style="display:inline-block;background:#1e40af;color:white;padding:14px 32px;border-radius:12px;text-decoration:none;font-weight:700;font-size:16px;margin:0 8px">🚔 Call Police (100)</a>
                </div>

                <div style="border-top:1px solid #334155;padding-top:16px;text-align:center;color:#475569;font-size:12px">
                  <p style="margin:0">This is an automated emergency alert from <strong>Women Safety EPS</strong>.</p>
                  <p style="margin:4px 0 0">If this is a false alarm, the user will update their status when safe.</p>
                </div>
              </td></tr>
            </table>
            </td></tr>
            </table>
            </body>
            </html>
        """.trimIndent()
    }

    private fun escapeHtml(text: String): String {
        return text
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&#39;")
    }

    private fun formatRelativeDuration(isoText: String?): String {
        if (isoText.isNullOrBlank()) {
            return "Unknown"
        }

        return runCatching {
            val timestamp = Instant.parse(isoText)
            val diff = Duration.between(timestamp, Instant.now())
            val minutes = diff.toMinutes().toInt()
            when {
                minutes < 0 -> "Just now"
                minutes < 120 -> "$minutes minutes ago"
                else -> "${minutes / 60} hrs ${minutes % 60} min ago"
            }
        }.getOrDefault("Unknown")
    }

    private fun currentLabel(): String {
        val now = java.time.ZonedDateTime.now()
        val hour = now.hour % 12
        val displayHour = if (hour == 0) 12 else hour
        val ampm = if (now.hour < 12) "AM" else "PM"
        return "${now.dayOfMonth.toString().padStart(2, '0')} ${now.month.name.lowercase().replaceFirstChar { it.uppercase() }} ${now.year}, ${String.format("%02d", displayHour)}:$ampm"
    }
}
