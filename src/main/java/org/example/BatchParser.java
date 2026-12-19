package org.example;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;

import java.io.FileOutputStream;
import java.io.FileDescriptor;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 第五个脚本：批量解析整个文件夹的体检报告，合并成一张总表。
 * 输出：全部体检数据.csv（每行一个检验项目）
 */
public class BatchParser {

    static final String DIR = "D:\\樊容辰\\尚颐堂体检报告解读助手\\HealthReport-PDF";
    static final String OUT = "D:\\Projects\\demo\\全部体检数据.csv";

    static final Pattern ROW = Pattern.compile(
            "^(.+?)\\s+(\\S+)\\s+(\\S+)\\s+([↓↑\\-])\\s+(.+)$");
    static final Pattern CODE = Pattern.compile("(\\d{8,})");

    public static void main(String[] args) throws Exception {

        System.setOut(new PrintStream(
                new FileOutputStream(FileDescriptor.out), true, StandardCharsets.UTF_8));

        // 1. 收集文件
        List<Path> files = new ArrayList<>();
        try (DirectoryStream<Path> ds = Files.newDirectoryStream(Paths.get(DIR), "*.pdf")) {
            for (Path p : ds) files.add(p);
        }
        files.sort(Comparator.comparing(p -> p.getFileName().toString()));

        List<String> csv = new ArrayList<>();
        csv.add("\uFEFF\"体检号\",\"姓名\",\"文件名\",\"项目名称\",\"缩写\",\"结果\",\"提示\",\"参考范围\",\"单位\"");

        int totalRows = 0, okFiles = 0;
        Map<String, Integer> perPerson = new LinkedHashMap<>();
        List<String> problems = new ArrayList<>();

        // 2. 逐个解析
        for (Path p : files) {
            String fileName = p.getFileName().toString();
            String base = fileName.substring(0, fileName.length() - 4);
            Matcher mc = CODE.matcher(base);
            String code = mc.find() ? mc.group(1) : "未知";
            String name = base.replaceAll("^\\d+", "").replaceAll("_\\d*$", "").trim();

            List<String[]> items = new ArrayList<>();
            try (PDDocument doc = PDDocument.load(p.toFile())) {
                PDFTextStripper s = new PDFTextStripper();
                s.setSortByPosition(true);
                String text = s.getText(doc);

                for (String line : text.split("\\R")) {
                    Matcher m = ROW.matcher(line.trim());
                    if (!m.matches()) continue;

                    String g2 = m.group(2).trim();
                    String g3 = m.group(3).trim();
                    String abbr, value, ref, unit;

                    if (g2.matches("\\d+(\\.\\d+)?")) {
                        // 一般检查类：项目 数值 单位 箭头 参考
                        abbr = "";
                        value = g2;
                        unit = g3;
                        ref = m.group(5).trim();
                    } else {
                        // 化验类：项目 缩写 结果 箭头 参考 [单位]
                        abbr = g2;
                        value = g3;
                        String refUnit = m.group(5).trim();
                        int sp = refUnit.indexOf(' ');
                        if (sp > 0) {
                            ref = refUnit.substring(0, sp);
                            unit = refUnit.substring(sp + 1).trim();
                        } else {
                            ref = refUnit;
                            unit = "";
                        }
                    }
                    items.add(new String[]{
                            m.group(1).trim(), abbr, value, m.group(4).trim(), ref, unit});
                }
            } catch (Exception e) {
                problems.add(fileName + "  ->  " + e.getClass().getSimpleName());
                continue;
            }

            if (items.isEmpty()) {
                problems.add(fileName + "  ->  0 项（可能是扫描件或模板不同）");
                continue;
            }

            okFiles++;
            perPerson.put(name, items.size());
            totalRows += items.size();

            for (String[] it : items) {
                csv.add("\"" + String.join("\",\"",
                        code, name, fileName, it[0], it[1], it[2], it[3], it[4], it[5]) + "\"");
            }
        }

        // 3. 写文件
        Files.write(Paths.get(OUT), csv, StandardCharsets.UTF_8);

        // 4. 汇报
        System.out.println("========================================");
        System.out.println("扫描文件    : " + files.size() + " 份");
        System.out.println("解析成功    : " + okFiles + " 份");
        System.out.println("有问题      : " + problems.size() + " 份");
        System.out.println("检验条目总数: " + totalRows + " 条");
        System.out.println("人均条目    : " + (okFiles > 0 ? totalRows / okFiles : 0) + " 项");
        System.out.println("========================================");

        if (!problems.isEmpty()) {
            System.out.println("\n【需要看的文件】");
            problems.forEach(s -> System.out.println("  " + s));
        }

        System.out.println("\n【项目数最少的 5 人】");
        perPerson.entrySet().stream()
                .sorted(Map.Entry.comparingByValue())
                .limit(5)
                .forEach(e -> System.out.println("  " + e.getKey() + ": " + e.getValue() + " 项"));

        System.out.println("\n【项目数最多的 5 人】");
        perPerson.entrySet().stream()
                .sorted(Map.Entry.<String, Integer>comparingByValue().reversed())
                .limit(5)
                .forEach(e -> System.out.println("  " + e.getKey() + ": " + e.getValue() + " 项"));

        System.out.println("\n总表已写入: " + OUT);
    }
}
