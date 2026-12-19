package org.example;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;

import java.io.File;
import java.io.IOException;

/**
 * 第三个脚本：打开一份体检报告 PDF，把里面的文字抽出来。
 *
 * 先做体检：页数多少、能不能抽出文字、抽出来长什么样。
 * 抽不出字 = 扫描件（图片），那就要上 OCR 了。
 */
public class PdfReader {

    public static void main(String[] args) {

        if (args.length == 0) {
            System.out.println("用法: PdfReader <报告PDF路径>");
            return;
        }
        String file = args[0];
        File f = new File(file);
        if (!f.exists()) {
            System.out.println("找不到文件: " + file);
            return;
        }
        System.out.println("文件大小: " + Math.round(f.length() / 1024.0) + " KB");

        try (PDDocument doc = PDDocument.load(f)) {

            System.out.println("PDF 页数: " + doc.getNumberOfPages());
            System.out.println("是否加密: " + doc.isEncrypted());

            PDFTextStripper stripper = new PDFTextStripper();
            stripper.setSortByPosition(true);   // 按坐标排序，尽量还原阅读顺序

            String text = stripper.getText(doc);

            System.out.println("抽出字符数: " + text.length());

            if (text.trim().isEmpty()) {
                System.out.println(">>> 没有抽出任何文字：这份很可能是扫描件（整页是图片）。");
                return;
            }

            System.out.println("================ 以下为抽出的原文（前 2500 字） ================");
            System.out.println(text.length() > 2500 ? text.substring(0, 2500) + "\n...[后面省略]" : text);

            // 全文另存一份，方便完整查看
            String outName = f.getName().replaceAll("\\.pdf$", "").replaceAll("^\\d+", "");
            java.nio.file.Path dump = Config.outputDir().resolve(outName + "_原文.txt");
            java.nio.file.Files.createDirectories(Config.outputDir());
            java.nio.file.Files.write(dump, text.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            System.out.println("\n全文已保存: " + dump);

        } catch (IOException e) {
            System.out.println("读取失败: " + e.getClass().getSimpleName() + " - " + e.getMessage());
        }
    }
}
