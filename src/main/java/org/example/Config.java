package org.example;

import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * 路径配置：把「报告放哪、结果放哪」从代码里拿出来。
 *
 * 优先级（高 → 低）：
 *   1. -Dreports.dir=... / -Doutput.dir=...   系统属性
 *   2. HEALTH_REPORT_DIR / HEALTH_OUTPUT_DIR  环境变量
 *   3. reports / output                       相对当前工作目录
 *
 * 这样换一家机构的报告，只改配置，不动代码。
 */
public final class Config {

    private Config() {
    }

    /** 体检报告 PDF 所在目录 */
    public static Path reportsDir() {
        return resolve("reports.dir", "HEALTH_REPORT_DIR", "reports");
    }

    /** 输出目录：解析出的 CSV、提示词、解读结果都写到这里 */
    public static Path outputDir() {
        return resolve("output.dir", "HEALTH_OUTPUT_DIR", "output");
    }

    private static Path resolve(String prop, String env, String fallback) {
        String v = System.getProperty(prop);
        if (v == null || v.isBlank()) {
            v = System.getenv(env);
        }
        return Paths.get(v == null || v.isBlank() ? fallback : v);
    }
}
