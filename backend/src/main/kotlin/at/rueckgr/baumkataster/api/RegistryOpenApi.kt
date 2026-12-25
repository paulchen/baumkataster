package at.rueckgr.baumkataster.api

import io.swagger.v3.oas.models.OpenAPI
import io.swagger.v3.oas.models.headers.Header
import io.swagger.v3.oas.models.media.StringSchema
import io.swagger.v3.oas.models.parameters.HeaderParameter
import org.springdoc.core.customizers.OpenApiCustomizer
import org.springframework.http.HttpHeaders
import org.springframework.stereotype.Component

@Component
class RegistryOpenApi(private val responses: RegistryResponses) : OpenApiCustomizer {
    override fun customise(api: OpenAPI) {
        api.components.schemas.getValue("TreeList").properties.getValue("trees").maxItems = responses.maxMarkers
        for (path in api.paths.values) {
            val operation = path.get ?: continue
            operation.addParametersItem(
                HeaderParameter().name(HttpHeaders.IF_NONE_MATCH).schema(StringSchema())
                    .description("ETag from a previous response for this URL"),
            )
            for (status in listOf("200", "304")) {
                operation.responses[status]?.addHeaderObject(HttpHeaders.ETAG, Header().schema(StringSchema()))
            }
        }
    }
}
