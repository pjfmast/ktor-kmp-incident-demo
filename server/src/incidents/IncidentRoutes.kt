@file:OptIn(io.ktor.utils.io.ExperimentalKtorApi::class)

package incident.server.incidents

import incident.server.auth.RoleAuthScheme
import incident.server.auth.authenticateWith
import incident.server.users.User
import incident.server.users.UserService
import incident.server.utils.ImageType
import incident.server.utils.currentInstant
import incident.server.utils.isQualifiedOfficial
import incident.server.utils.normalizeLicensePlate
import incident.server.vehicles.toResponse
import incident.server.utils.toDefaultLocalDateTime
import incident.server.utils.userId
import incident.core.core.ApiError
import incident.core.core.PaginatedItemResponse
import incident.core.incidents.*
import incident.core.users.Role
import io.ktor.http.*
import io.ktor.http.content.*
import io.ktor.server.auth.*
import io.ktor.server.plugins.*
import io.ktor.server.plugins.ratelimit.*
import io.ktor.server.request.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import io.ktor.server.sse.*
import io.ktor.server.util.*
import io.ktor.sse.*
import io.ktor.util.cio.*
import io.ktor.utils.io.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.io.readByteArray
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

// An upload must have one of these extensions AND content of the matching type (see ImageType).
// The images are stored as uploaded and never decoded by the server.
private val ALLOWED_IMAGE_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp")
private const val MAX_IMAGE_BYTES = 15L * 1024 * 1024

// An anonymous reporter cannot prove that a report is theirs, so photos can only be added to an
// anonymous report shortly after it was created (the app uploads them right after creating it)
private val ANONYMOUS_UPLOAD_WINDOW = 15.minutes

val REPORTS_RATE_LIMIT = RateLimitName("reports")
val UPLOADS_RATE_LIMIT = RateLimitName("uploads")

fun Route.incidentRoutes(
    incidentService: IncidentService,
    userService: UserService,
    roleAuth: RoleAuthScheme
) {
    // Anyone may create an Incident, if anonymous the issuer cannot edit the Incident later.
    // When an authenticated user creates an Incident, the userId identifies the user who created this Incident.
    // Rate limited per IP address, because this is possible without an account.
    authenticateWithOptional(roleAuth) {
        rateLimit(REPORTS_RATE_LIMIT) {
            post { createIncident(incidentService) }
        }
        rateLimit(UPLOADS_RATE_LIMIT) {
            post("/{incidentId}/images") { uploadIncidentImages(incidentService) }
        }
    }

    // Only ADMIN or OFFICIAL (a "qualified official") may access these routes;
    // Ktor responds with 403 Forbidden for any other authenticated user.
    authenticateWith(roleAuth, roles = setOf(Role.OFFICIAL)) {
        get { getAllIncidents(incidentService) }
        get("/paginated") { getIncidentsPaginated(incidentService) }
        patch("/{incidentId}/priority") { changeIncidentPriority(incidentService) }
        patch("/{incidentId}/status") { changeIncidentStatus(incidentService) }
        // TODO: [SSE Stap 5] SSE endpoint /stream beveiligen voor functionarissen (Role.OFFICIAL)
        sse("/stream") { streamIncidents(incidentService) }
    }

    // Routes for any authenticated user; ownership is checked per incident
    authenticateWith(roleAuth) {
        get("/my-incidents") { getMyIncidents(incidentService) }
        get("/{incidentId}") { getIncidentById(incidentService, userService) }
        get("/{incidentId}/images/{fileName}") { getIncidentImage(incidentService) }
        delete("/{incidentId}") { deleteIncident(incidentService) }
        put("/{incidentId}") { updateIncident(incidentService) }
    }
}

private suspend fun RoutingContext.createIncident(incidentService: IncidentService) {
    val createIncidentRequest = call.receive<CreateIncidentRequest>()
    val userId: Long? = call.userId()

    val createdIncident = incidentService.create(
        createIncidentRequest.toModel(Incident.NEW_INCIDENT_ID, userId)
    )

    val response = createdIncident.toResponse()
    // TODO: [SSE Stap 6] Incidentmutaties broadcasten via incidentService.notifyChange(...)
    incidentService.notifyChange(
        IncidentStreamEvent(
            eventType = "INCIDENT_CREATED",
            incident = response
        )
    )

    call.response.header(
        name = "id",
        value = createdIncident.id.toString()
    )
    call.respond(HttpStatusCode.Created, response)
}

private suspend fun RoutingContext.uploadIncidentImages(incidentService: IncidentService) {
    val incidentId: Long by call.pathParameters

    val foundIncident = incidentService.findById(incidentId)
        ?: throw NotFoundException("Incident with id $incidentId not found")

    val mayAddPhotos = isQualifiedOfficial() ||
            foundIncident.isReportedByCurrentUser(call.userId()) ||
            (foundIncident.isAnonymous && currentInstant() < foundIncident.createdAt + ANONYMOUS_UPLOAD_WINDOW)
    if (!mayAddPhotos) {
        call.respond(
            HttpStatusCode.Forbidden,
            ApiError("Only the reporter or an official may add photos to this incident.")
        )
        return
    }

    var fileDescription = ""
    val uploadedFileNames = mutableListOf<String>()
    // the reason the upload was rejected; the remaining parts are then skipped
    var rejection: String? = null

    val multipartData = call.receiveMultipart(formFieldLimit = 1024 * 1024 * 100)

    multipartData.forEachPart { part ->
        try {
            if (rejection != null) {
                return@forEachPart
            }

            when (part) {
                is PartData.FormItem -> {
                    fileDescription = part.value
                }

                is PartData.FileItem -> {
                    val rawFileName = part.originalFileName ?: ""
                    val rawExtension = File(rawFileName).extension.lowercase()

                    if (rawExtension !in ALLOWED_IMAGE_EXTENSIONS) {
                        call.application.environment.log.warn(
                            "Rejected upload for incident $incidentId: unsupported extension '$rawExtension' from '$rawFileName'"
                        )
                        rejection = "Invalid file type '$rawExtension'. Allowed types: ${ALLOWED_IMAGE_EXTENSIONS.joinToString(", ")}"
                        return@forEachPart
                    }
                    val normalizedExtension = if (rawExtension == "jpg") "jpeg" else rawExtension

                    // Read at most one byte more than allowed, to detect a file that is too large
                    val bytes = part.provider().readBuffer(MAX_IMAGE_BYTES + 1).readByteArray()
                    if (bytes.size > MAX_IMAGE_BYTES) {
                        rejection = "Image '$rawFileName' is larger than ${MAX_IMAGE_BYTES / (1024 * 1024)} MB"
                        return@forEachPart
                    }
                    // The extension is chosen by the client, so check that the content matches it
                    if (ImageType.detect(bytes)?.extension != normalizedExtension) {
                        call.application.environment.log.warn(
                            "Rejected upload for incident $incidentId: content of '$rawFileName' is not a $normalizedExtension image"
                        )
                        rejection = "File '$rawFileName' is not a valid ${normalizedExtension.uppercase()} image"
                        return@forEachPart
                    }

                    // Ensure destination directory exists
                    val uploadDir = File(INCIDENT_IMAGES_DIR)
                    if (!uploadDir.exists()) {
                        uploadDir.mkdirs()
                    }

                    // A random name, so photos cannot be found by guessing (incident1-image1, ...)
                    val fileName = "${UUID.randomUUID()}.$normalizedExtension"
                    val destinationFile = File(getImageUploadPath(fileName))

                    call.application.environment.log.info(
                        "Uploading image for incident $incidentId: $fileName (original: $rawFileName)"
                    )

                    withContext(Dispatchers.IO) { destinationFile.writeBytes(bytes) }

                    incidentService.addImage(incidentId, fileName)
                    uploadedFileNames.add(fileName)
                }

                else -> {}
            }
        } finally {
            part.release()
        }
    }

    rejection?.let { message ->
        call.respond(HttpStatusCode.BadRequest, ApiError(message))
        return
    }
    if (uploadedFileNames.isEmpty()) {
        call.respond(HttpStatusCode.BadRequest, ApiError("No files were uploaded"))
    } else if (uploadedFileNames.size == 1) {
        call.respond(
            HttpStatusCode.OK,
            "${fileDescription.ifBlank { "Image" }} is uploaded for incident with id: $incidentId as ${uploadedFileNames[0]}"
        )
    } else {
        call.respond(
            HttpStatusCode.OK,
            "${uploadedFileNames.size} images uploaded for incident with id: $incidentId"
        )
    }
}

/**
 * A photo may show license plates, faces or homes, so only the reporter and officials get it. A
 * photo of someone else's incident gives 404 (not 403), so its existence is not revealed either.
 */
private suspend fun RoutingContext.getIncidentImage(incidentService: IncidentService) {
    val incidentId: Long by call.pathParameters
    val fileName: String by call.pathParameters

    val incident = incidentService.findById(incidentId) ?: throw NotFoundException()
    val mayView = isQualifiedOfficial() || incident.isReportedByCurrentUser(call.userId())
    // only a file that belongs to this incident: this also rules out paths like ../../secret
    if (!mayView || fileName !in incident.images) throw NotFoundException()

    val file = File(getImageUploadPath(fileName))
    if (!file.isFile) throw NotFoundException()
    call.respondFile(file)
}

private suspend fun RoutingContext.getAllIncidents(incidentService: IncidentService) {
    val incidents = incidentService.findAll()
    call.respond(incidents.map { it.toResponse() })
}

private const val MAX_PAGE_SIZE = 100

// e.g. ?status=REPORTED&status=ASSIGNED; also accepts one comma-separated value
private inline fun <reified E : Enum<E>> Parameters.enumSet(name: String): Set<E> =
    getAll(name).orEmpty()
        .flatMap { it.split(",") }
        .filter { it.isNotBlank() }
        .map { value ->
            enumValues<E>().firstOrNull { it.name == value.trim() }
                ?: throw BadRequestException("Unknown value '$value' for '$name'")
        }
        .toSet()

private suspend fun RoutingContext.getIncidentsPaginated(incidentService: IncidentService) {
    val page: Int? by call.queryParameters
    val pageSize: Int? by call.queryParameters

    val currentPage = page ?: 1
    val currentPageSize = pageSize ?: 10

    // Validate parameters
    if (currentPage <= 0 || currentPageSize <= 0 || currentPageSize > MAX_PAGE_SIZE) {
        call.respond(HttpStatusCode.BadRequest, ApiError("Page must be positive and pageSize between 1 and $MAX_PAGE_SIZE"))
        return
    }

    // Search and filters; an unknown enum value gives 400 Bad Request
    val parameters = call.queryParameters
    val filter = IncidentFilter(
        search = parameters["search"],
        searchCategories = parameters.enumSet("searchCategory"),
        searchStatuses = parameters.enumSet("searchStatus"),
        searchPriorities = parameters.enumSet("searchPriority"),
        categories = parameters.enumSet("category"),
        statuses = parameters.enumSet("status"),
        priorities = parameters.enumSet("priority")
    )

    // Get paginated incidents
    (val incidents = items, val totalCount) = incidentService.findPaginated(currentPage, currentPageSize, filter)

    // Map to response objects and wrap in PaginatedItemResponse
    val paginatedResponse = PaginatedItemResponse(
        data = incidents.map { it.toResponse() },
        totalCount = totalCount.toInt()
    )

    call.respond(paginatedResponse)
}

private suspend fun RoutingContext.changeIncidentPriority(incidentService: IncidentService) {
    val incidentId: Long by call.pathParameters

    val changePriorityRequest = call.receive<ChangePriorityRequest>()
    val foundIncident = incidentService.findById(incidentId)
        ?: throw NotFoundException()

    val updatedIncident = foundIncident.copy(
        priority = changePriorityRequest.priority,
        updatedAt = currentInstant()
    )

    val savedIncident = incidentService.save(updatedIncident)
    val response = savedIncident.toResponse()
    incidentService.notifyChange(
        IncidentStreamEvent(
            eventType = "INCIDENT_PRIORITY_CHANGED",
            incident = response
        )
    )
    call.respond(HttpStatusCode.OK, response)
}

private suspend fun RoutingContext.changeIncidentStatus(incidentService: IncidentService) {
    val incidentId: Long by call.pathParameters

    val changeStatusRequest = call.receive<ChangeStatusRequest>()
    val foundIncident = incidentService.findById(incidentId)
        ?: throw NotFoundException()

    val updatedIncident = incidentService.changeStatus(foundIncident, changeStatusRequest.status)
    val response = updatedIncident.toResponse()
    incidentService.notifyChange(
        IncidentStreamEvent(
            eventType = "INCIDENT_STATUS_CHANGED",
            incident = response
        )
    )
    call.respond(HttpStatusCode.OK, response)
}

private suspend fun RoutingContext.getMyIncidents(incidentService: IncidentService) {
    // Get the current authenticated user directly from the typed principal
    val user = call.principal<User>()!!
    val userId = user.id
    val incidents = incidentService.findIncidentsReportedByUser(userId)

    call.respond(incidents.map { it.toResponse() })
}

private suspend fun RoutingContext.getIncidentById(
    incidentService: IncidentService,
    userService: UserService
) {
    val incidentId: Long by call.pathParameters

    val foundIncident = incidentService.findById(incidentId)
        ?: throw NotFoundException()

    val userId = call.userId()

    // A qualified official may get any Incident, a normal USER can only get their own reported Incidents
    if (isQualifiedOfficial() || foundIncident.isReportedByCurrentUser(userId)) {
        // Fetch reporter details if the incident was reported by an authenticated user
        val reporter = foundIncident.reportedBy?.let { reporterId ->
            userService.findById(reporterId)
        }
        call.respond(foundIncident.toResponse(reporter))
    } else {
        call.respond(HttpStatusCode.NotFound)
    }
}

private suspend fun RoutingContext.deleteIncident(incidentService: IncidentService) {
    val incidentId: Long by call.pathParameters
    val foundIncident = incidentService.findById(incidentId)
        ?: throw NotFoundException()

    val userId = call.userId()
    val hasPermission = isQualifiedOfficial() || foundIncident.isReportedByCurrentUser(userId)

    // 1. Guard clause: exit early if the user is not authorized to delete this incident
    if (!hasPermission) {
        throw NotFoundException("Incident with id $incidentId not found")
    }

    val response = foundIncident.toResponse()

    // 2. Execute the delete operation and handle the result explicitly
    val deleteIsSuccess = incidentService.delete(incidentId)
    if (!deleteIsSuccess) {
        throw IllegalStateException("Failed to delete incident with id $incidentId")
    }

    incidentService.notifyChange(
        IncidentStreamEvent(
            eventType = "INCIDENT_DELETED",
            incident = response
        )
    )

    call.respond(HttpStatusCode.NoContent)
}

private suspend fun RoutingContext.updateIncident(incidentService: IncidentService) {
    val incidentId: Long by call.pathParameters

    val updateRequest = call.receive<UpdateIncidentRequest>()
    val foundIncident = incidentService.findById(incidentId)
        ?: throw NotFoundException()

    val userId = call.userId()

    val canModify = !foundIncident.isResolved
            && (isQualifiedOfficial() || foundIncident.isReportedByCurrentUser(userId))
    if (!canModify) {
        call.respond(
            HttpStatusCode.Forbidden,
            ApiError("Only an official or the user who reported this incident may modify it, and only while it is unresolved.")
        )
        return
    }

    // Apply updates only to fields that are provided in the request
    val category = updateRequest.category ?: foundIncident.category
    val updatedIncident = foundIncident.copy(
        category = category,
        // a license plate (and its vehicle) only belongs to a car nuisance report
        licensePlate = if (category == Category.CAR_NUISANCE) foundIncident.licensePlate else null,
        vehicle = if (category == Category.CAR_NUISANCE) foundIncident.vehicle else null,
        description = updateRequest.description ?: foundIncident.description,
        latitude = updateRequest.latitude ?: foundIncident.latitude,
        longitude = updateRequest.longitude ?: foundIncident.longitude,
        updatedAt = currentInstant()
    )

    val savedIncident = incidentService.save(updatedIncident)
    val response = savedIncident.toResponse()
    incidentService.notifyChange(
        IncidentStreamEvent(
            eventType = "INCIDENT_UPDATED",
            incident = response
        )
    )
    call.respond(HttpStatusCode.OK, response)
}

// TODO: [SSE Stap 7] Stream-handler bouwen met custom 2s heartbeat (Ktor 3.5+) en events-collector
private suspend fun ServerSSESession.streamIncidents(incidentService: IncidentService) {
    heartbeat {
        period = 1.seconds
        eventProvider = {
            ServerSentEvent(
                event = "heartbeat",
                data = "ts=${currentInstant()}"
            )
        }
    }

    incidentService.events.collect { streamEvent ->
        send(
            ServerSentEvent(
                id = streamEvent.incident.id.toString(),
                event = streamEvent.eventType,
                data = Json.encodeToString(streamEvent)
            )
        )
    }
}

fun CreateIncidentRequest.toModel(incidentId: Long, userId: Long?): Incident =
    Incident(
        id = incidentId,
        reportedBy = userId,

        description = this.description,
        priority = this.priority,
        category = this.category,

        latitude = this.latitude,
        longitude = this.longitude,
        licensePlate = if (this.category == Category.CAR_NUISANCE) normalizeLicensePlate(this.licensePlate) else null
    )

fun Incident.toResponse(user: User? = null): IncidentResponse =
    IncidentResponse(
        reportedBy = this.reportedBy,
        reporter = user?.let {
            ReporterResponse(
                id = it.id,
                username = it.username,
                email = it.email,
                avatar = it.avatar
            )
        },
        category = this.category,
        description = this.description,
        latitude = this.latitude,
        longitude = this.longitude,
        images = this.images,
        priority = this.priority,
        status = this.status,
        createdAt = this.createdAt.toDefaultLocalDateTime(),
        updatedAt = this.updatedAt.toDefaultLocalDateTime(),
        completedAt = this.completedAt?.toDefaultLocalDateTime(),
        dueAt = this.dueAt.toDefaultLocalDateTime(),
        isAnonymous = this.isAnonymous,
        licensePlate = this.licensePlate,
        vehicle = this.vehicle?.toResponse(),
        id = this.id
    )
