package com.ems.teachmate.curriculum.infrastructure.seed;

import com.ems.teachmate.curriculum.application.command.TaxonomySeedFile;
import com.ems.teachmate.curriculum.application.service.TaxonomySeedService;
import java.io.IOException;
import java.io.InputStream;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

@Component
@RequiredArgsConstructor
@ConditionalOnProperty(
    prefix = "teachmate.curriculum.taxonomy-seed",
    name = "enabled",
    havingValue = "true")
public class TaxonomySeedRunner implements ApplicationRunner {
  private final TaxonomySeedService service;
  private final ObjectMapper json;

  @Override
  public void run(ApplicationArguments arguments) throws IOException {
    for (Resource resource :
        new PathMatchingResourcePatternResolver()
            .getResources("classpath*:taxonomy/gdpt-2018/*.json")) {
      seed(resource);
    }
  }

  public void seed(Resource resource) throws IOException {
    try (InputStream input = resource.getInputStream()) {
      service.seed(json.readValue(input, TaxonomySeedFile.class));
    }
  }
}
