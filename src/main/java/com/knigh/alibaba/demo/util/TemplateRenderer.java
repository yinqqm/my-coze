package com.knigh.alibaba.demo.util;

import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.regex.*;

/**
 * 变量模板渲染
 */
public final class TemplateRenderer {
    private static final Pattern VAR = Pattern.compile("\\{\\{\\s*([\\w.\\-]+)\\s*}}");

    private TemplateRenderer() {}

    public static String render(String template, Map<String, Object> vars) {
        if (template == null || template.isEmpty()) return "";
        Matcher m = VAR.matcher(template);
        StringBuilder sb = new StringBuilder();
        while (m.find()) {
            Object v = vars.get(m.group(1));
            m.appendReplacement(sb, Matcher.quoteReplacement(v == null ? "" : String.valueOf(v)));
        }
        m.appendTail(sb);
        return sb.toString();
    }

    public static Set<String> referencedVars(String template) {
        Set<String> vars = new LinkedHashSet<>();
        if (template == null) return vars;
        Matcher m = VAR.matcher(template);
        while (m.find()) vars.add(m.group(1));
        return vars;
    }
}