package com.ems.teachmate.support;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import com.networknt.schema.Error;
import com.networknt.schema.Schema;
import com.networknt.schema.SchemaLocation;
import com.networknt.schema.SchemaRegistry;
import com.networknt.schema.dialect.Dialect;
import com.networknt.schema.dialect.Dialects;
import com.networknt.schema.format.PatternFormat;
import java.io.IOException;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.snakeyaml.engine.v2.api.Load;
import org.snakeyaml.engine.v2.api.LoadSettings;
import org.snakeyaml.engine.v2.schema.CoreSchema;
import org.springframework.http.MediaType;
import org.springframework.http.server.PathContainer;
import org.springframework.web.util.pattern.PathPattern;
import org.springframework.web.util.pattern.PathPatternParser;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

public final class OpenApiResponses {
  private static final String DOCUMENT = "https://contracts.example.test/openapi.json";
  private static final JsonMapper JSON =
      JsonMapper.builder().enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS).build();
  private static final JsonNode API = readOpenApi();
  // Match ajv-formats' syntax-only email check. Test domains need no public DNS suffix.
  private static final PatternFormat EMAIL =
      PatternFormat.of(
          "email",
          "(?i)^[a-z0-9!#$%&'*+/=?^_`{|}~-]+(?:\\.[a-z0-9!#$%&'*+/=?^_`{|}~-]+)*"
              + "@(?:[a-z0-9](?:[a-z0-9-]*[a-z0-9])?\\.)+[a-z0-9](?:[a-z0-9-]*[a-z0-9])?\\z",
          "format");
  private static final SchemaRegistry REGISTRY =
      SchemaRegistry.withDialect(
          Dialect.builder(Dialects.getOpenApi31()).format(EMAIL).build(),
          builder -> builder.schemas(Map.of(DOCUMENT, API.toString())));
  private static final Map<String, Operation> OPERATIONS = indexOperations();
  private static final Map<String, Schema> SCHEMAS = new ConcurrentHashMap<>();

  private OpenApiResponses() {}

  public static void assertMatches(String operationId, int status, HttpResponse<?> response) {
    Operation operation = OPERATIONS.get(operationId);
    assertNotNull(operation, () -> "Unknown OpenAPI operation " + operationId);
    assertEquals(operation.method(), response.request().method(), operationId);
    assertTrue(
        operation.path().matches(PathContainer.parsePath(response.request().uri().getRawPath())),
        () -> "Response request did not match the OpenAPI route for " + operationId);
    assertEquals(status, response.statusCode(), operationId);
    assertTrue(
        response
            .headers()
            .firstValue("X-Correlation-Id")
            .filter(value -> !value.isBlank())
            .isPresent(),
        () -> operationId + " is missing X-Correlation-Id");
    assertBody(
        operationId,
        status,
        response.headers().firstValue("Content-Type").orElse(""),
        response.body());
  }

  static void assertBody(String operationId, int status, String contentType, Object body) {
    Operation operation = OPERATIONS.get(operationId);
    assertNotNull(operation, () -> "Unknown OpenAPI operation " + operationId);
    String label = operationId + " HTTP " + status;
    String pointer = operation.pointer() + "/responses/" + status;
    JsonNode definition = API.at(pointer);
    assertTrue(!definition.isMissingNode(), () -> label + " is not declared in OpenAPI");
    if (definition.has("$ref")) {
      String ref = definition.path("$ref").asString();
      assertTrue(ref.startsWith("#/"), () -> label + " must use a local response reference");
      pointer = ref.substring(1);
      definition = API.at(pointer);
      assertTrue(
          !definition.isMissingNode(), () -> label + " has an unresolved response reference");
    }
    if (!definition.has("content")) {
      assertTrue(empty(body), () -> label + " must have no response body");
      return;
    }

    assertTrue(!contentType.isBlank(), () -> label + " is missing Content-Type");
    MediaType mediaType = MediaType.parseMediaType(contentType);
    String media = mediaType.getType() + "/" + mediaType.getSubtype();
    JsonNode schema = definition.path("content").path(media).path("schema");
    assertTrue(!schema.isMissingNode(), () -> label + " has undeclared Content-Type " + media);
    assertTrue(!empty(body), () -> label + " must have a response body");
    if ("binary".equals(schema.path("format").asString())) {
      assertTrue(body instanceof byte[], () -> label + " must be captured as binary");
      return;
    }
    assertTrue(
        mediaType.getSubtype().equals("json") || mediaType.getSubtype().endsWith("+json"),
        () -> label + " has an unsupported response schema for " + media);

    JsonNode payload;
    try {
      payload = body instanceof byte[] bytes ? JSON.readTree(bytes) : JSON.readTree((String) body);
    } catch (JacksonException exception) {
      fail(label + " response body is not valid JSON");
      return;
    }
    assertTrue(payload != null && !payload.isMissingNode(), () -> label + " is missing JSON");
    String schemaLocation = DOCUMENT + "#" + pointer + "/content/" + escape(media) + "/schema";
    Schema validator =
        SCHEMAS.computeIfAbsent(
            schemaLocation,
            location -> {
              Schema compiled = REGISTRY.getSchema(SchemaLocation.of(location));
              compiled.initializeValidators();
              return compiled;
            });
    List<Error> errors =
        validator.validate(
            payload,
            context -> context.executionConfig(config -> config.formatAssertionsEnabled(true)));
    // Keep payload values (including access tokens and user data) out of test reports.
    assertTrue(
        errors.isEmpty(),
        () ->
            label
                + " response schema violations: "
                + errors.stream()
                    .map(error -> error.getEvaluationPath() + " (" + error.getKeyword() + ")")
                    .distinct()
                    .toList());
    if ("application/problem+json".equals(media)) {
      assertEquals(status, payload.path("status").asInt(), label + " Problem Details status");
    }
  }

  private static boolean empty(Object body) {
    return body == null
        || (body instanceof String text && text.isEmpty())
        || (body instanceof byte[] bytes && bytes.length == 0);
  }

  private static Map<String, Operation> indexOperations() {
    String prefix = API.path("servers").path(0).path("url").asString();
    Map<String, Operation> operations = new HashMap<>();
    API.path("paths")
        .properties()
        .forEach(
            path -> {
              PathPattern route = PathPatternParser.defaultInstance.parse(prefix + path.getKey());
              path.getValue()
                  .properties()
                  .forEach(
                      method -> {
                        if (method.getValue().hasNonNull("operationId")) {
                          operations.put(
                              method.getValue().path("operationId").asString(),
                              new Operation(
                                  method.getKey().toUpperCase(Locale.ROOT),
                                  route,
                                  "/paths/" + escape(path.getKey()) + "/" + method.getKey()));
                        }
                      });
            });
    return Map.copyOf(operations);
  }

  private static JsonNode readOpenApi() {
    Path relative = Path.of("contracts", "openapi", "openapi-skeleton.yaml");
    for (Path root = Path.of("").toAbsolutePath(); root != null; root = root.getParent()) {
      Path contract = root.resolve(relative);
      if (Files.isRegularFile(contract)) {
        // Resolve YAML aliases before handing the OpenAPI tree to the JSON Schema validator.
        Load yaml =
            new Load(
                LoadSettings.builder()
                    .setSchema(new CoreSchema())
                    .setMaxAliasesForCollections(1_000)
                    .build());
        try {
          return JSON.valueToTree(yaml.loadFromString(Files.readString(contract)));
        } catch (IOException exception) {
          throw new IllegalStateException("Cannot read " + contract, exception);
        }
      }
    }
    throw new IllegalStateException("Cannot find " + relative + " from the test working directory");
  }

  private static String escape(String segment) {
    return segment.replace("~", "~0").replace("/", "~1");
  }

  private record Operation(String method, PathPattern path, String pointer) {}
}
