package org.example;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;

import java.io.FileDescriptor;
import java.io.FileOutputStream;
import java.io.PrintStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 第九个脚本：批量跑全部体检报告，一份一份生成解读。
 *
 * 流程：PDF -> 解析指标 -> 拼提示词 -> 调豆包 -> 存解读
 * 已生成过的会自动跳过，中断了再跑一次就能续上。
 *
 * 用法: BatchInterpreter [最多处理几份]
 */
public class BatchInterpreter {

    static final String DIR  = "D:\\樊容辰\\尚颐堂体检报告解读助手\\HealthReport-PDF";
    static final String OUT_DIR = "D:\\Projects\\demo\\解读结果";
    static final String URL = "https://ark.cn-beijing.volces.com/api/v3/chat/completions";
    static final String MODEL = "doubao-seed-2-2-turbo-261215";

    static final Pattern P_SEX_AGE = Pattern.compile("(\\S+?)\\s*\\((男|女)\\s*\\)\\s*(\\d+)\\s*岁");
    static final Pattern P_UNIT = Pattern.compile("单\\s+位\\s+(.+)");
    static final Pattern P_DATE = Pattern.compile("检查日期\\s*(\\d{4}-\\d{2}-\\d{2})");
    static final Pattern P_CODE = Pattern.compile("检查号[:：]\\s*(\\d{8,})");
    static final Pattern ROW = Pattern.compile("^(.+?)\\s+(\\S+)\\s+(\\S+)\\s+([↓↑\\-])\\s+(.+)$");
    static final Pattern CODE = Pattern.compile("(\\d{8,})");

    public static void main(String[] args) throws Exception {

        System.setOut(new PrintStream(
                new FileOutputStream(FileDescriptor.out), true, StandardCharsets.UTF_8));

        String apiKey = System.getenv("ARK_API_KEY");
        if (apiKey == null || apiKey.isBlank()) {
            System.out.println("缺少环境变量 ARK_API_KEY");
            return;
        }

        int limit = args.length > 0 ? Integer.parseInt(args[0]) : Integer.MAX_VALUE;

        Files.createDirectories(Paths.get(OUT_DIR));

        List<Path> files = new ArrayList<>();
        try (DirectoryStream<Path> ds = Files.newDirectoryStream(Paths.get(DIR), "*.pdf")) {
            for (Path p : ds) files.add(p);
        }
        files.sort(Comparator.comparing(p -> p.getFileName().toString()));

        HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(15)).build();
        int done = 0, skipped = 0, failed = 0, noData = 0;
        long totalTokens = 0;
        long t0 = System.currentTimeMillis();

        for (Path pdf : files) {
            if (done >= limit) break;

            String fileName = pdf.getFileName().toString();
            String base = fileName.substring(0, fileName.length() - 4);
            String name = base.replaceAll("^\\d+", "").replaceAll("_\\d*$", "").trim();
            Path outFile = Paths.get(OUT_DIR, "解读结果_" + name + ".txt");

            if (Files.exists(outFile)) {
                skipped++;
                continue;
            }

            try {
                // 1. 读 PDF
                String text;
                try (PDDocument doc = PDDocument.load(pdf.toFile())) {
                    PDFTextStripper s = new PDFTextStripper();
                    s.setSortByPosition(true);
                    text = s.getText(doc);
                }

                // 2. 解析
                List<String[]> items = new ArrayList<>();
                for (String line : text.split("\\R")) {
                    Matcher m = ROW.matcher(line.trim());
                    if (!m.matches()) continue;
                    String g2 = m.group(2).trim();
                    String g3 = m.group(3).trim();
                    String abbr, value, ref, unit;
                    if (g2.matches("\\d+(\\.\\d+)?")) {
                        abbr = ""; value = g2; unit = g3; ref = m.group(5).trim();
                    } else {
                        abbr = g2; value = g3;
                        String ru = m.group(5).trim();
                        int sp = ru.indexOf(' ');
                        if (sp > 0) { ref = ru.substring(0, sp); unit = ru.substring(sp + 1).trim(); }
                        else { ref = ru; unit = ""; }
                    }
                    items.add(new String[]{m.group(1).trim(), abbr, value, m.group(4).trim(), ref, unit});
                }

                if (items.isEmpty()) {
                    noData++;
                    System.out.println("[跳过] " + name + "：没有检验数据（可能只做了心电图）");
                    Files.writeString(outFile, "本次套餐未包含化验项目，无检验数据可解读。", StandardCharsets.UTF_8);
                    continue;
                }

                // 3. 基本信息
                String sex = "", age = "", unitName = "", date = "", code = "";
                Matcher m1 = P_SEX_AGE.matcher(text); if (m1.find()) { sex = m1.group(2); age = m1.group(3); }
                Matcher m2 = P_UNIT.matcher(text);    if (m2.find()) unitName = m2.group(1).trim();
                Matcher m3 = P_DATE.matcher(text);    if (m3.find()) date = m3.group(1);
                Matcher m4 = P_CODE.matcher(text);    if (m4.find()) code = m4.group(1);

                long abn = items.stream().filter(r -> !r[3].equals("-")).count();

                // 4. 拼提示词
                StringBuilder sb = new StringBuilder();
                sb.append("# 体检报告解读任务\n\n");
                sb.append("你是一位有 20 年临床经验的全科医生，正在为一位体检客户撰写报告解读。\n");
                sb.append("客户不是医疗从业者，看不懂化验单上的数字和箭头。\n\n");
                sb.append("## 一、受检者信息\n\n");
                sb.append("- 姓名：").append(name).append("\n");
                sb.append("- 性别：").append(sex).append("\n");
                sb.append("- 年龄：").append(age).append(" 岁\n");
                sb.append("- 体检机构：尚颐堂体检中心\n");
                sb.append("- 体检日期：").append(date).append("\n");
                sb.append("- 套餐来源：").append(unitName).append("\n\n");
                sb.append("## 二、检验数据\n\n");
                sb.append("共 ").append(items.size()).append(" 项，其中异常 ").append(abn).append(" 项");
                sb.append("（↓ 表示低于参考范围，↑ 表示高于参考范围，- 表示正常）。\n\n");
                sb.append("| 项目 | 结果 | 提示 | 参考范围 | 单位 |\n|---|---|---|---|---|\n");
                for (String[] it : items) {
                    sb.append("| ").append(it[0]).append(" | ").append(it[2]).append(" | ")
                      .append(it[3]).append(" | ").append(it[4]).append(" | ").append(it[5]).append(" |\n");
                }
                sb.append("\n## 三、你的任务\n\n");
                sb.append("请输出一份给客户看的解读，结构如下：\n\n");
                sb.append("### 1. 总体印象（3 句话以内）\n说清整体情况：主要问题集中在哪个系统，需不需要重视。\n\n");
                sb.append("### 2. 需要关注的指标（按医学重要性排序）\n");
                sb.append("把异常项**按医学意义归类**，不要一个项目一段地罗列。\n");
                sb.append("每一类要说清：这是什么问题、可能带来什么后果、严重程度如何。\n\n");
                sb.append("### 3. 生活建议\n");
                sb.append("给 3-5 条**具体可执行**的建议。禁止出现“注意饮食”“适量运动”这类空话，");
                sb.append("要写成具体数量、频率、强度。\n\n");
                sb.append("### 4. 复查与就医建议\n");
                sb.append("区分三档：需要尽快复查的、可以 3-6 个月后复查的、出现什么情况必须去医院的。\n\n");
                sb.append("## 四、硬性要求\n\n");
                sb.append("1. **用大白话**，把专业指标翻译成生活化的比喻。\n");
                sb.append("2. **不制造恐慌**：轻度异常要说清“很多人都有，不用紧张”。\n");
                sb.append("3. **不做诊断、不开药**：可以说“建议到某科评估”，绝不能写“你得了某病，需要吃什么药”。\n");
                sb.append("4. **不推荐具体药品和保健品品牌**。\n");
                sb.append("5. **结尾必须加**：本解读基于本次体检数据生成，仅供健康参考，不能替代医生诊断，具体诊疗请遵医嘱。\n");
                sb.append("6. 全文控制在 1200 字以内。\n");

                // 5. 调 API
                String body = """
                        {
                          "model": "%s",
                          "messages": [{"role": "user", "content": "%s"}],
                          "thinking": {"type": "disabled"},
                          "max_tokens": 2000,
                          "stream": false
                        }
                        """.formatted(MODEL, escapeJson(sb.toString()));

                HttpRequest req = HttpRequest.newBuilder()
                        .uri(URI.create(URL))
                        .header("Content-Type", "application/json")
                        .header("Authorization", "Bearer " + apiKey)
                        .timeout(Duration.ofSeconds(180))
                        .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
                        .build();

                long s0 = System.currentTimeMillis();
                HttpResponse<String> resp = client.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
                double sec = (System.currentTimeMillis() - s0) / 1000.0;

                if (resp.statusCode() != 200) {
                    failed++;
                    System.out.println("[失败] " + name + " 状态码 " + resp.statusCode());
                    continue;
                }

                String answer = extractContent(resp.body());
                if (answer == null || answer.isBlank()) {
                    failed++;
                    System.out.println("[失败] " + name + " 没解析出内容");
                    continue;
                }

                Files.writeString(outFile, answer, StandardCharsets.UTF_8);

                Matcher mu = Pattern.compile("\"total_tokens\"\\s*:\\s*(\\d+)").matcher(resp.body());
                if (mu.find()) totalTokens += Long.parseLong(mu.group(1));

                done++;
                System.out.println(String.format("[%d/%d] %s  异常%2d项  %5.1fs  %d字",
                        done, Math.min(limit, files.size()), name, abn, sec, answer.length()));

            } catch (Exception e) {
                failed++;
                System.out.println("[异常] " + name + " : " + e.getClass().getSimpleName() + " " + e.getMessage());
            }
        }

        double totalSec = (System.currentTimeMillis() - t0) / 1000.0;
        System.out.println("========================================");
        System.out.println("本次生成    : " + done + " 份");
        System.out.println("已存在跳过  : " + skipped + " 份");
        System.out.println("无化验数据  : " + noData + " 份");
        System.out.println("失败        : " + failed + " 份");
        System.out.println("总 tokens   : " + totalTokens);
        System.out.println("总耗时      : " + String.format("%.1f", totalSec) + " 秒");
        System.out.println("输出目录    : " + OUT_DIR);
        System.out.println("========================================");
    }

    static String escapeJson(String s) {
        return s.replace("\\", "\\\\").replace("\"", "\\\"")
                .replace("\r", "").replace("\n", "\\n").replace("\t", "\\t");
    }

    static String extractContent(String json) {
        int idx = json.indexOf("\"content\"");
        if (idx < 0) return null;
        int p = idx + 9;
        while (p < json.length() && json.charAt(p) != ':') p++;
        if (p >= json.length()) return null;
        while (p < json.length() && json.charAt(p) != '"') p++;
        if (p >= json.length()) return null;
        p++;

        StringBuilder sb = new StringBuilder();
        boolean escape = false;
        for (int i = p; i < json.length(); i++) {
            char c = json.charAt(i);
            if (escape) {
                switch (c) {
                    case 'n': sb.append('\n'); break;
                    case 't': sb.append('\t'); break;
                    case 'r': sb.append('\r'); break;
                    case '"': sb.append('"'); break;
                    case '\\': sb.append('\\'); break;
                    case '/': sb.append('/'); break;
                    case 'u':
                        if (i + 4 < json.length()) {
                            try {
                                sb.append((char) Integer.parseInt(json.substring(i + 1, i + 5), 16));
                                i += 4;
                            } catch (NumberFormatException e) {
                                sb.append("\\u");
                            }
                        }
                        break;
                    default: sb.append(c);
                }
                escape = false;
            } else if (c == '\\') {
                escape = true;
            } else if (c == '"') {
                break;
            } else {
                sb.append(c);
            }
        }
        return sb.toString();
    }
}
