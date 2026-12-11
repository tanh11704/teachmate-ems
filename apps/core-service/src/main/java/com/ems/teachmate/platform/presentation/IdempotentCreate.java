package com.ems.teachmate.platform.presentation;

import com.ems.teachmate.platform.application.port.in.IdempotentCreateUseCase;
import com.ems.teachmate.platform.application.service.RequestHash;
import com.ems.teachmate.tenancy.domain.TenantContext;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Instant;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

@Component
@RequiredArgsConstructor
public class IdempotentCreate {
  private final IdempotentCreateUseCase requests;
  private final ObjectMapper json;
  private final HttpServletRequest request;

  public ApiResponse<?> execute(
      TenantContext tenant,
      String operation,
      String key,
      Object body,
      String permission,
      Supplier<?> create) {
    return executeForResource(
        tenant, operation, key, null, body, permission, () -> new CreateResult(create.get(), true));
  }

  public ApiResponse<?> executeForResource(
      TenantContext tenant,
      String operation,
      String key,
      String resourceId,
      Object body,
      String permission,
      Supplier<CreateResult> create) {
    String bodyHash = bodyHash(body);
    String response =
        requests.execute(
            tenant,
            operation,
            key,
            resourceId == null ? bodyHash : RequestHash.sha256(resourceId + ":" + bodyHash),
            permission,
            () -> {
              CreateResult result = create.get();
              return json.writeValueAsString(
                  new ApiResponse<>(
                      true,
                      result.created() ? "RESOURCE_CREATED" : "REQUEST_SUCCEEDED",
                      result.created()
                          ? "Tạo dữ liệu thành công."
                          : "Yêu cầu đã được xử lý thành công.",
                      result.body(),
                      new ApiResponse.Meta(Instant.now(), tenant.correlationId())));
            });
    return json.readValue(response, ApiResponse.class);
  }

  public record CreateResult(Object body, boolean created) {}

  private String bodyHash(Object body) {
    String captured = (String) request.getAttribute(CreateBodyHashAdvice.ATTRIBUTE);
    return captured == null ? RequestHash.sha256(json.writeValueAsString(body)) : captured;
  }
}
