package com.knigh.alibaba.demo.exception;

import com.alibaba.cloud.ai.graph.exception.GraphStateException;
import com.knigh.alibaba.demo.controller.WorkflowController;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.Map;
import java.util.NoSuchElementException;

@RestControllerAdvice(assignableTypes = WorkflowController.class)
public class ApiExceptionHandler {

    @ExceptionHandler({IllegalArgumentException.class, GraphStateException.class})
    public ResponseEntity<Map<String, String>> badRequest(Exception e) {
        return ResponseEntity.badRequest().body(Map.of("message", String.valueOf(e.getMessage())));
    }

    @ExceptionHandler(NoSuchElementException.class)
    public ResponseEntity<Map<String, String>> notFound(Exception e) {
        return ResponseEntity.status(404).body(Map.of("message", String.valueOf(e.getMessage())));
    }
}