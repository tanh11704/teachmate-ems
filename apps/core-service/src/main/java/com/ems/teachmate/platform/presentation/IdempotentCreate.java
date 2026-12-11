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
    String response =
        requests.execute(
            tenant,
            operation,
            key,
            bodyHash(body),
            permission,
            () ->
                json.writeValueAsString(
                    new ApiResponse<>(
                        true,
                        "RESOURCE_CREATED",
                        "Tạo dữ liệu thành công.",
                        create.get(),
                        new ApiResponse.Meta(Instant.now(), tenant.correlationId()))));
    return json.readValue(response, ApiResponse.class);
  }

  private String bodyHash(Object body) {
    String captured = (String) request.getAttribute(CreateBodyHashAdvice.ATTRIBUTE);
    return captured == null ? RequestHash.sha256(json.writeValueAsString(body)) : captured;
  }
}
