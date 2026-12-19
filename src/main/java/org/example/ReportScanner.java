package org.example;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 扫描（已去重的）体检报告文件夹，生成一份清单 CSV。
 * 只读文件名和文件大小，不打开 PDF 内容，不涉及报文内容。
 *
 * 先生成临时文件再替换，这样即使 CSV 正被 Excel/WPS 打开也不会写坏。
 */
public class ReportScanner {

    // 报告目录与输出位置统一由 Config 提供，见 Config.reportsDir() / outputDir()

    // 文件名里连续 8 位以上数字 = 体检号
    static final Pattern CODE = Pattern.compile("(\\d{8,})");

    public static void main(String[] args) throws IOException {

        // 体检号 -> 属于这个人的文件
        Map<String, List<Path>> byCode = new TreeMap<>();
        int total = 0;

        try (DirectoryStream<Path> stream = Files.newDirectoryStream(Config.reportsDir(), "*.pdf")) {
            for (Path p : stream) {
                total++;
                Matcher m = CODE.matcher(p.getFileName().toString());
                String code = m.find() ? m.group(1) : "未知";
                byCode.computeIfAbsent(code, k -> new ArrayList<>()).add(p);
            }
        }

        // 拼 CSV，开头 \uFEFF 是 BOM，让 Excel 认得出 UTF-8，中文不乱码
        List<String> rows = new ArrayList<>();
        rows.add("\uFEFF序号,体检号,姓名,文件大小KB,文件名");

        int n = 0;
        for (Map.Entry<String, List<Path>> e : byCode.entrySet()) {
            String code = e.getKey();
            for (Path p : e.getValue()) {
                String name = nameOf(p.getFileName().toString(), code);
                long kb = Math.round(Files.size(p) / 1024.0);
                rows.add((++n) + "," + code + "," + name + "," + kb + "," + p.getFileName());
            }
        }

        // 先写 .tmp，再替换正式文件：目标被占用时不会写坏原文件
        Files.createDirectories(Config.outputDir());
        Path out = Config.outputDir().resolve("报告清单.csv");
        Path tmp = out.resolveSibling(out.getFileName() + ".tmp");
        Files.write(tmp, rows, StandardCharsets.UTF_8);

        System.out.println("PDF 文件总数      : " + total);
        System.out.println("患者数（体检号）  : " + byCode.size());

        try {
            Files.move(tmp, out, StandardCopyOption.REPLACE_EXISTING);
            System.out.println("清单已写入        : " + out.toAbsolutePath());
        } catch (IOException ex) {
            System.out.println("!! 目标文件被占用，已先生成临时文件: " + tmp);
            System.out.println("!! 请关闭 Excel/WPS 后重跑这一句，或手动用 tmp 覆盖");
        }
    }

    /** 从「…662610060002闫倩倩.pdf」里截出姓名 */
    static String nameOf(String fileName, String code) {
        String base = fileName.substring(0, fileName.length() - 4);
        int i = base.indexOf(code);
        if (i < 0) return "";
        return base.substring(i + code.length()).replaceAll("_\\d*$", "").trim();
    }
}
