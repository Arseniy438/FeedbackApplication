package com.example.feedback.config;

import com.fasterxml.jackson.databind.cfg.CoercionAction;
import com.fasterxml.jackson.databind.cfg.CoercionInputShape;
import com.fasterxml.jackson.databind.type.LogicalType;
import org.springframework.boot.autoconfigure.jackson.Jackson2ObjectMapperBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
public class JsonConfig {
  @Bean
  Jackson2ObjectMapperBuilderCustomizer strictScalarTypes() {
    return builder ->
        builder.postConfigurer(
            mapper -> {
              for (CoercionInputShape shape :
                  new CoercionInputShape[] {
                    CoercionInputShape.Integer, CoercionInputShape.Float, CoercionInputShape.Boolean
                  }) {
                mapper
                    .coercionConfigFor(LogicalType.Textual)
                    .setCoercion(shape, CoercionAction.Fail);
              }
              for (CoercionInputShape shape :
                  new CoercionInputShape[] {
                    CoercionInputShape.String, CoercionInputShape.Integer, CoercionInputShape.Float
                  }) {
                mapper
                    .coercionConfigFor(LogicalType.Boolean)
                    .setCoercion(shape, CoercionAction.Fail);
              }
              for (CoercionInputShape shape :
                  new CoercionInputShape[] {
                    CoercionInputShape.Float, CoercionInputShape.String, CoercionInputShape.Boolean
                  }) {
                mapper
                    .coercionConfigFor(LogicalType.Integer)
                    .setCoercion(shape, CoercionAction.Fail);
              }
            });
  }
}
