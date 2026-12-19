package org.example;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 第七个脚本：第一次调用大模型 API。
 *
 * 三件事：发一个 HTTP POST 请求、带上 API Key、把返回的 JSON 里那句话抠出来。
 * 只用 JDK 自带的 HttpClient，不装任何第三方库。
 *
 * Key 从环境变量读，绝不写死在代码里——写死了迟早会跟着代码泄露出去。
 */
public class FirstApiCall {

    // 火山方舟（豆包）调用地址。换平台就改这里和模型名
    static final String URL = "https://ark.cn-beijing.volces.com/api/v3/chat/completions";
    static final String MODEL = "doubao-seed-2-2-turbo-261215";

    public static void main(String[] args) throws Exception {

        String apiKey = System.getenv("ARK_API_KEY");
        if (apiKey == null || apiKey.isBlank()) {
            System.out.println("========================================");
            System.out.println("没有找到环境变量 ARK_API_KEY");
            System.out.println("========================================");
            System.out.println("设置方法（PowerShell，设完要重启 IDEA）：");
            System.out.println("  [System.Environment]::SetEnvironmentVariable('ARK_API_KEY','你的key','User')");
            System.out.println();
            System.out.println("或者更省事：IDEA 右上角 Run 配置 -> Environment variables 里加一行");
            System.out.println("  ARK_API_KEY=你的key");
            return;
        }

        System.out.println("Key 已读取，长度 " + apiKey.length() + " 位，前缀 " + apiKey.substring(0, Math.min(6, apiKey.length())) + "...");

        // 请求体：model 用哪个模型，messages 是对话内容
        String body = """
                {
                  "model": "%s",
                  "messages": [
                    {"role": "user", "content": "用一句话解释血压是什么，不超过40字"}
                  ],
                  "thinking": {"type": "disabled"},
                  "stream": false
                }
                """.formatted(MODEL);

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(URL))
                .header("Content-Type", "application/json")
                .header("Authorization", "Bearer " + apiKey)
                .timeout(Duration.ofSeconds(60))
                .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
                .build();

        System.out.println("正在请求 " + URL + " ...");
        long start = System.currentTimeMillis();

        HttpClient client = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(15))
                .build();

        HttpResponse<String> response =
                client.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));

        long cost = System.currentTimeMillis() - start;

        System.out.println("========================================");
        System.out.println("HTTP 状态码: " + response.statusCode());
        System.out.println("耗时       : " + cost + " 毫秒");
        System.out.println("========================================");

        if (response.statusCode() != 200) {
            System.out.println("请求失败，原始返回：");
            System.out.println(response.body());
            return;
        }

        // 从 JSON 里抠出 content 字段
        String text = response.body();
        Matcher m = Pattern.compile("\"content\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"").matcher(text);
        if (m.find()) {
            String answer = m.group(1)
                    .replace("\\n", "\n")
                    .replace("\\\"", "\"")
                    .replace("\\\\", "\\");
            System.out.println("模型回答：");
            System.out.println(answer);
        } else {
            System.out.println("没能从返回里找到 content，原始内容：");
            System.out.println(text);
        }

        // 顺便看看这次花了多少钱
        Matcher mu = Pattern.compile("\"total_tokens\"\\s*:\\s*(\\d+)").matcher(text);
        if (mu.find()) {
            System.out.println();
            System.out.println("本次消耗 tokens: " + mu.group(1));
        }
    }
}
