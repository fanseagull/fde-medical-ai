package org.example;

import java.io.FileDescriptor;
import java.io.FileOutputStream;
import java.io.PrintStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Duration;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 第八个脚本：读提示词文件 -> 调豆包 API -> 保存解读结果。
 *
 * 用法: ReportInterpreter <提示词txt路径> [输出txt路径]
 * 不传输出路径时，默认存到 D:\Projects\demo\解读结果_姓名.txt
 */
public class ReportInterpreter {

    static final String URL = "https://ark.cn-beijing.volces.com/api/v3/chat/completions";
    static final String MODEL = "doubao-seed-2-2-turbo-261215";

    public static void main(String[] args) throws Exception {

        System.setOut(new PrintStream(
                new FileOutputStream(FileDescriptor.out), true, StandardCharsets.UTF_8));

        if (args.length == 0) {
            System.out.println("用法: ReportInterpreter <提示词txt路径> [输出txt路径]");
            return;
        }

        Path promptPath = Paths.get(args[0]);
        if (!Files.exists(promptPath)) {
            System.out.println("找不到提示词文件: " + promptPath);
            return;
        }

        String apiKey = System.getenv("ARK_API_KEY");
        if (apiKey == null || apiKey.isBlank()) {
            System.out.println("缺少环境变量 ARK_API_KEY");
            return;
        }

        String prompt = Files.readString(promptPath, StandardCharsets.UTF_8);
        System.out.println("提示词字符数: " + prompt.length());

        String body = """
                {
                  "model": "%s",
                  "messages": [
                    {"role": "user", "content": "%s"}
                  ],
                  "thinking": {"type": "disabled"},
                  "max_tokens": 2000,
                  "stream": false
                }
                """.formatted(MODEL, escapeJson(prompt));

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(URL))
                .header("Content-Type", "application/json")
                .header("Authorization", "Bearer " + apiKey)
                .timeout(Duration.ofSeconds(180))
                .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
                .build();

        System.out.println("正在生成解读，请稍候...");
        long start = System.currentTimeMillis();

        HttpClient client = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(15))
                .build();
        HttpResponse<String> response =
                client.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));

        double seconds = (System.currentTimeMillis() - start) / 1000.0;
        System.out.println("状态码: " + response.statusCode() + "，耗时 " + seconds + " 秒");

        if (response.statusCode() != 200) {
            System.out.println("失败，原始返回：");
            System.out.println(response.body());
            return;
        }

        String text = response.body();
        String answer = extractContent(text);
        if (answer == null) {
            System.out.println("没解析出 content，原始返回（前 500 字）：");
            System.out.println(text.substring(0, Math.min(500, text.length())));
            return;
        }

        Path out;
        if (args.length > 1) {
            out = Paths.get(args[1]);
        } else {
            String name = promptPath.getFileName().toString()
                    .replace("AI解读输入_", "").replace(".txt", "");
            Files.createDirectories(Config.outputDir());
            out = Config.outputDir().resolve("解读结果_" + name + ".txt");
        }
        Files.writeString(out, answer, StandardCharsets.UTF_8);

        System.out.println("========================================");
        System.out.println(answer);
        System.out.println("========================================");
        System.out.println("已保存: " + out);

        Matcher mu = Pattern.compile("\"total_tokens\"\\s*:\\s*(\\d+)").matcher(text);
        if (mu.find()) System.out.println("本次消耗 tokens: " + mu.group(1));
    }

    static String escapeJson(String s) {
        return s.replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\r", "")
                .replace("\n", "\\n")
                .replace("\t", "\\t");
    }

    /**
     * 从返回的 JSON 里手工抠出 content 字段。
     * 不用正则：那种 (?:[^"\\]|\\.)* 写法在长文本上会递归爆栈。
     * 这里逐字符扫，线性的，稳。
     */
    static String extractContent(String json) {
        int idx = json.indexOf("\"content\"");
        if (idx < 0) return null;

        int p = idx + 9;
        while (p < json.length() && json.charAt(p) != ':') p++;   // 找到冒号
        if (p >= json.length()) return null;
        while (p < json.length() && json.charAt(p) != '"') p++;   // 找到起始引号
        if (p >= json.length()) return null;
        p++;                                                      // 跳过起始引号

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
