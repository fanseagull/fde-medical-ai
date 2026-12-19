package org.example;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 第四个脚本：从体检报告里把「检验项目表」抽成结构化数据，输出 CSV。
 *
 * 抓的是这种行（PDF 里每行都是这个模板）：
 *   白细胞计数 WBC 2.57 ↓ 4.00-10.00 10^9/L
 *   项目名     缩写 结果 提示 参考范围 单位
 */
public class PdfParser {

    /**
     * 用「提示」列的箭头当锚点定位列：项目名 缩写 结果 提示 参考值 [单位]
     * 结果列兼容两种：数值（2.57）和定性（阴性 / 阳性）
     */
    static final Pattern ROW = Pattern.compile(
            "^(.+?)\\s+(\\S+)\\s+(\\S+)\\s+([↓↑\\-])\\s+(.+)$");

    public static void main(String[] args) throws Exception {

        System.setOut(new java.io.PrintStream(
                new java.io.FileOutputStream(java.io.FileDescriptor.out), true, StandardCharsets.UTF_8));

        // 必须传入一份 PDF 的路径
        if (args.length == 0) {
            System.out.println("用法: PdfParser <报告PDF路径>");
            System.out.println("示例: PdfParser \"reports/662610150001某某.pdf\"");
            return;
        }
        String file = args[0];
        String fileName = new File(file).getName();
        String baseName = fileName.substring(0, fileName.length() - 4);
        String outName = baseName.replaceAll("^\\d+", "");   // 去掉体检号，只留姓名
        Files.createDirectories(Config.outputDir());
        Path out = Config.outputDir().resolve(outName + "_检验结果.csv");

        List<String[]> rows = new ArrayList<>();
        int pages = 0;

        try (PDDocument doc = PDDocument.load(new File(file))) {
            pages = doc.getNumberOfPages();
            PDFTextStripper stripper = new PDFTextStripper();
            stripper.setSortByPosition(true);
            String text = stripper.getText(doc);

            for (String line : text.split("\\R")) {
                Matcher m = ROW.matcher(line.trim());
                if (!m.matches()) continue;

                // 「参考值 单位」这一坨再切开：有空格就用空格分，没空格就是纯参考值（定性项）
                String refUnit = m.group(5).trim();
                String ref, unit;
                int sp = refUnit.indexOf(' ');
                if (sp > 0) {
                    ref = refUnit.substring(0, sp);
                    unit = refUnit.substring(sp + 1).trim();
                } else {
                    ref = refUnit;
                    unit = "";
                }

                rows.add(new String[]{
                        m.group(1).trim(),   // 项目
                        m.group(2).trim(),   // 缩写
                        m.group(3).trim(),   // 结果
                        m.group(4).trim(),   // 提示
                        ref,                 // 参考范围
                        unit                 // 单位
                });
            }
        }

        // ---- 统计 ----
        long low = rows.stream().filter(r -> r[3].equals("↓")).count();
        long high = rows.stream().filter(r -> r[3].equals("↑")).count();
        long normal = rows.size() - low - high;

        System.out.println("========================================");
        System.out.println("页数        : " + pages);
        System.out.println("解析出项目  : " + rows.size() + " 项");
        System.out.println("偏低 ↓      : " + low + " 项");
        System.out.println("偏高 ↑      : " + high + " 项");
        System.out.println("正常 -      : " + normal + " 项");
        System.out.println("========================================");

        // ---- 打印异常项 ----
        System.out.println("【异常项明细】");
        for (String[] r : rows) {
            if (!r[3].equals("-")) {
                System.out.println(String.format("  %-18s %-8s %8s %s  参考 %s %s",
                        r[0], r[1], r[2], r[3], r[4], r[5]));
            }
        }

        // ---- 写 CSV ----
        List<String> csv = new ArrayList<>();
        csv.add("\uFEFF序号,项目名称,缩写,结果,提示,参考范围,单位");
        int n = 0;
        for (String[] r : rows) {
            csv.add((++n) + "," + String.join(",", r));
        }
        Files.write(out, csv, StandardCharsets.UTF_8);
        System.out.println("\n明细已写入: " + out);
    }
}
