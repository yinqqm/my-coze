package com.knigh.alibaba.demo.engine;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.knigh.alibaba.demo.model.WorkflowDef;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.regex.Pattern;
import java.util.stream.Stream;

@Component
public class WorkflowRepository {

    private static final Pattern ID = Pattern.compile("^[A-Za-z0-9_-]{1,64}$");
    private final Path dir;
    private final ObjectMapper mapper;

    public WorkflowRepository(@Value("${workflow.store-dir:data/workflows}") String dir,
                              ObjectMapper mapper) throws IOException {
        this.dir = Path.of(dir);
        this.mapper = mapper;
        Files.createDirectories(this.dir);
    }

    public static void checkId(String id) {
        if (id == null || !ID.matcher(id).matches())
            throw new IllegalArgumentException("工作流 ID 只能包含字母、数字、下划线和连字符（最长 64 位）");
    }

    public void save(WorkflowDef def) throws IOException {
        checkId(def.id());
        mapper.writerWithDefaultPrettyPrinter().writeValue(file(def.id()).toFile(), def);
    }

    public Optional<WorkflowDef> find(String id) {
        checkId(id);                                    // 同时防止路径穿越
        Path f = file(id);
        if (!Files.exists(f)) return Optional.empty();
        try {
            return Optional.of(mapper.readValue(f.toFile(), WorkflowDef.class));
        } catch (IOException e) {
            throw new IllegalStateException("读取工作流失败: " + id, e);
        }
    }

    public List<WorkflowDef> list() {
        try (Stream<Path> s = Files.list(dir)) {
            return s.filter(p -> p.toString().endsWith(".json")).sorted().map(p -> {
                try { return mapper.readValue(p.toFile(), WorkflowDef.class); }
                catch (IOException e) { return null; }
            }).filter(Objects::nonNull).toList();
        } catch (IOException e) {
            return List.of();
        }
    }

    private Path file(String id) { return dir.resolve(id + ".json"); }
}