package org.example;

import java.io.FileDescriptor;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 第二个脚本：把重复的体检报告挑出来，移动到「重复文件」子目录。
 *
 * 规则：同一个体检号有多个文件时，
 *   - 保留文件名里不含「已压缩」的那一份（原始版）；
 *   - 其余全部移动到 重复文件/ 目录下（不删除，随时可以移回来）。
 *
 * DRY_RUN = true 时只打印计划，不动文件。
 */
public class DuplicateMover {

    static final Path DIR = Paths.get("D:\\樊容辰\\尚颐堂体检报告解读助手\\HealthReport-PDF");
    static final Path DUP_DIR = DIR.resolve("重复文件");

    /** true = 只看不动；确认无误后改成 false 再运行。 */
    static final boolean DRY_RUN = false;

    static final Pattern CODE = Pattern.compile("(\\d{8,})");

    public static void main(String[] args) throws IOException {

        // 让中文在命令行里正常显示（配合 chcp 65001）
        System.setOut(new PrintStream(
                new FileOutputStream(FileDescriptor.out), true, StandardCharsets.UTF_8));

        // ---------- 第一步：分组（和上一个脚本一样） ----------
        Map<String, List<Path>> byCode = new TreeMap<>();
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(DIR, "*.pdf")) {
            for (Path p : stream) {
                Matcher m = CODE.matcher(p.getFileName().toString());
                if (m.find()) {
                    byCode.computeIfAbsent(m.group(1), k -> new ArrayList<>()).add(p);
                }
            }
        }

        // ---------- 第二步：给每个体检号定「留哪份」 ----------
        Files.createDirectories(DUP_DIR);

        int keepCount = 0;
        int moveCount = 0;
        List<String> samples = new ArrayList<>();

        for (Map.Entry<String, List<Path>> entry : byCode.entrySet()) {
            List<Path> files = entry.getValue();

            // 优先找原始版（文件名不含「已压缩」）
            Path keeper = null;
            for (Path p : files) {
                if (!p.getFileName().toString().contains("已压缩")) {
                    keeper = p;
                    break;
                }
            }
            // 兜底：如果全是压缩版，就留第一份，避免把人家的报告全挪走
            if (keeper == null) {
                keeper = files.get(0);
            }

            keepCount++;

            for (Path p : files) {
                if (p.equals(keeper)) {
                    continue;
                }
                if (samples.size() < 4) {
                    samples.add("  " + entry.getKey() + "  留: " + keeper.getFileName()
                            + "    移: " + p.getFileName());
                }
                if (!DRY_RUN) {
                    Files.move(p, DUP_DIR.resolve(p.getFileName()));
                }
                moveCount++;
            }
        }

        // ---------- 第三步：汇报 ----------
        System.out.println("========================================");
        System.out.println("患者数（体检号）: " + keepCount);
        System.out.println("移入重复目录    : " + moveCount + " 份");
        System.out.println("原目录剩余      : " + (keepCount) + " 份");
        System.out.println("----------------------------------------");
        System.out.println("样例（前 4 组）：");
        for (String s : samples) {
            System.out.println(s);
        }
        System.out.println("========================================");
        if (DRY_RUN) {
            System.out.println(">>> 当前是预览模式，没有移动任何文件。");
            System.out.println(">>> 确认无误后，把代码里的 DRY_RUN 改成 false，再运行一次。");
        } else {
            System.out.println(">>> 完成。重复文件在：" + DUP_DIR);
        }
    }
}
