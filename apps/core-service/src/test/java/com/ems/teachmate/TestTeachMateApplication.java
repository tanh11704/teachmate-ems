package com.ems.teachmate;

import org.springframework.boot.SpringApplication;

public class TestTeachMateApplication {

  public static void main(String[] args) {
    SpringApplication.from(TeachMateApplication::main)
        .with(TestcontainersConfiguration.class)
        .run(args);
  }
}
