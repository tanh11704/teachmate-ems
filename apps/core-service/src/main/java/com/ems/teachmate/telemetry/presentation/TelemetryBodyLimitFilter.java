package com.ems.teachmate.telemetry.presentation;

import com.ems.teachmate.observability.CorrelationIdFilter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.URI;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.web.filter.OncePerRequestFilter;
import tools.jackson.databind.ObjectMapper;

public class TelemetryBodyLimitFilter extends OncePerRequestFilter {
  private final RequestMatcher telemetryBatch;
  private final int maxBatchBytes;
  private final ObjectMapper json;

  public TelemetryBodyLimitFilter(String apiPrefix, int maxBatchBytes, ObjectMapper json) {
    this.telemetryBatch =
        PathPatternRequestMatcher.withDefaults()
            .matcher(HttpMethod.POST, apiPrefix + "/telemetry/batch");
    this.maxBatchBytes = maxBatchBytes;
    this.json = json;
  }

  @Override
  protected boolean shouldNotFilter(HttpServletRequest request) {
    return !telemetryBatch.matches(request)
        || !(SecurityContextHolder.getContext().getAuthentication()
            instanceof JwtAuthenticationToken);
  }

  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain chain)
      throws ServletException, IOException {
    if (request.getContentLengthLong() > maxBatchBytes) {
      reject(request, response);
      return;
    }
    // Read at most one byte beyond the budget, including chunked input and trailing bytes
    // a JSON parser might otherwise never consume.
    byte[] body = request.getInputStream().readNBytes(maxBatchBytes + 1);
    if (body.length > maxBatchBytes) {
      reject(request, response);
      return;
    }
    chain.doFilter(new BufferedRequest(request, body), response);
  }

  private void reject(HttpServletRequest request, HttpServletResponse response) throws IOException {
    response.setStatus(HttpStatus.PAYLOAD_TOO_LARGE.value());
    response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
    ProblemDetail problem =
        ProblemDetail.forStatusAndDetail(
            HttpStatus.PAYLOAD_TOO_LARGE, "Lô dữ liệu vượt quá kích thước cho phép.");
    problem.setType(URI.create("https://teachmate.example/problems/telemetry-batch-too-large"));
    problem.setTitle("Lô telemetry quá lớn");
    problem.setProperty("code", "TELEMETRY_BATCH_TOO_LARGE");
    problem.setProperty("correlationId", request.getAttribute(CorrelationIdFilter.ATTRIBUTE));
    json.writeValue(response.getOutputStream(), problem);
  }

  private static class BufferedRequest extends HttpServletRequestWrapper {
    private final ServletInputStream stream;

    BufferedRequest(HttpServletRequest request, byte[] body) {
      super(request);
      ByteArrayInputStream bytes = new ByteArrayInputStream(body);
      stream =
          new ServletInputStream() {
            @Override
            public int read() {
              return bytes.read();
            }

            @Override
            public int read(byte[] buffer, int offset, int length) {
              return bytes.read(buffer, offset, length);
            }

            @Override
            public boolean isFinished() {
              return bytes.available() == 0;
            }

            @Override
            public boolean isReady() {
              return true;
            }

            @Override
            public void setReadListener(ReadListener listener) {
              throw new UnsupportedOperationException("Telemetry uses synchronous request reads");
            }
          };
    }

    @Override
    public ServletInputStream getInputStream() {
      return stream;
    }
  }
}
