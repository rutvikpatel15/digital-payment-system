package com.rutvik.payment.local;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.swagger.v3.oas.models.*;
import io.swagger.v3.oas.models.headers.Header;
import io.swagger.v3.oas.models.info.*;
import io.swagger.v3.oas.models.media.*;
import io.swagger.v3.oas.models.parameters.Parameter;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.security.*;
import java.io.IOException;
import java.util.*;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.ClassPathResource;

@Configuration(proxyBeanMethods=false)
class ApiDocumentation {
    private static final Set<String> PUBLIC=Set.of("/api/v1/auth/login","/api/v1/auth/register","/api/v1/auth/refresh");
    private static final String CORRELATION="X-Correlation-ID";

    @Bean OpenApiCustomizer localContracts(ObjectMapper mapper) throws IOException {
        JsonNode examples;
        try (var stream=new ClassPathResource("api-examples.json").getInputStream()) {
            examples=mapper.readTree(stream);
        }
        return api -> {
            api.info(new Info().title("Digital Payment System · Local API").version("v1")
                .contact(new Contact().name("Rutvik Dhami"))
                .description("Simulated INR only. Register or log in, then use Authorize with the access token. "
                    +"An accepted payment is pending until settlement. Examples show representative fields."));
            api.getComponents().addSecuritySchemes("accessToken",new SecurityScheme()
                .type(SecurityScheme.Type.HTTP).scheme("bearer").bearerFormat("JWT"));
            api.getComponents().addSchemas("LocalError",new ObjectSchema()
                .addProperty("error",new StringSchema()).addProperty("time",new DateTimeSchema()));
            api.getPaths().forEach((path,item)->item.readOperationsMap().forEach((verb,op)->{
                var entry=examples.path(verb.name().toLowerCase(Locale.ROOT)+" "+path);
                if(entry.isMissingNode()) return;
                String summary=entry.get("summary").asText();
                boolean admin=path.startsWith("/api/v1/admin/");
                boolean open=PUBLIC.contains(path);
                op.setTags(List.of(entry.get("tag").asText()));
                op.setSummary(summary);
                String description=summary+". "+(open?"Public.":admin?"Administrator token required.":"Use your own resources and bearer token.");
                if(entry.path("request").has("amount") || path.endsWith("deposits") || path.endsWith("refund"))
                    description+=" Use positive INR with at most 17 integer and two fractional digits.";
                if(path.contains("/webhooks")) description+=" Signing must be configured. Loopback is restricted to enabled test fixtures.";
                if(path.endsWith("/users/{id}") && verb==PathItem.HttpMethod.PUT) description+=" Display name is required, up to 120 characters.";
                op.setDescription(description);
                if(!open) op.addSecurityItem(new SecurityRequirement().addList("accessToken"));
                op.addParametersItem(new Parameter().in("header").name(CORRELATION).required(false)
                    .schema(new UUIDSchema()).description("Optional trace UUID. Missing or invalid values are replaced."));
                for(var p:op.getParameters()){
                    switch(p.getName()){
                        case "page" -> p.description("Zero-based page number").example(0);
                        case "size" -> p.description("Page size from 1 to 100").example(20);
                        case "previous" -> p.description("Current checkout UUID. Required when replacing a terminal checkout.");
                        case "amount" -> p.example(3);
                        case "Idempotency-Key" -> p.description("Use one nonblank key per intent. Reuse only for an identical retry. "
                            +(path.endsWith("refund")?"Required with amount.":"")).example(path.endsWith("checkout") ? "33333333-3333-4333-8333-333333333333" : "demo-order-001");
                    }
                }
                if(op.getRequestBody()!=null) example(op.getRequestBody().getContent(),entry.get("request"),mapper);
                op.getResponses().forEach((status,response)->{
                    if(status.startsWith("2")) example(response.getContent(),entry.get("response"),mapper);
                });
                var responses=op.getResponses();
                if(!open || path.endsWith("login") || path.endsWith("refresh"))
                    responses.addApiResponse("401",new ApiResponse().description("Missing or invalid credentials or expired session"));
                if(!open) responses.addApiResponse("403",new ApiResponse().description("Access denied"));
                if(entry.has("request") || op.getParameters().size()>1) error(op,"400","Validation failed");
                if(path.contains("{") || path.endsWith("payments"))
                    responses.addApiResponse("404",new ApiResponse().description("Resource missing or unavailable to this account"));
                if(path.endsWith("/auth/register"))
                    responses.addApiResponse("409",new ApiResponse().description("Email already registered"));
                else if(verb!=PathItem.HttpMethod.GET && !open && (verb!=PathItem.HttpMethod.DELETE || path.endsWith("/checkout")))
                    error(op,"409","Conflicting state or existing record");
                responses.values().forEach(response->response.addHeaderObject(CORRELATION,
                    new Header().description("Trace identifier").schema(new UUIDSchema())));
            }));
        };
    }

    private static void example(Content content, JsonNode value, ObjectMapper mapper) {
        if(content==null || value==null) return;
        var any=content.remove("*/*");
        if(any!=null) content.putIfAbsent("application/json",any);
        var json=content.get("application/json");
        if(json!=null) json.setExample(mapper.convertValue(value,Object.class));
    }

    private static void error(Operation op,String code,String message) {
        op.getResponses().addApiResponse(code,new ApiResponse().description(message)
            .content(new Content().addMediaType("application/json",new MediaType()
                .schema(new Schema<>().$ref("#/components/schemas/LocalError"))
                .example(Map.of("error",message,"time","2026-12-28T10:00:00Z")))));
    }
}
