package org.example;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;

import java.io.File;
import java.io.FileDescriptor;
import java.io.FileOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 第六个脚本：把一份体检报告 + 解读要求，拼成一段可以直接粘给 AI 的提示词。
 * 输出：AI解读输入\AI解读输入_姓名.txt
 */
public class PromptBuilder {

    static final String OUT_DIR = "D:\\Projects\\demo\\AI解读输入";

    static final Pattern P_SEX_AGE = Pattern.compile("(\\S+?)\\s*\\((男|女)\\s*\\)\\s*(\\d+)\\s*岁");
    static final Pattern P_UNIT   = Pattern.compile("单\\s+位\\s+(.+)");
    static final Pattern P_DATE   = Pattern.compile("检查日期\\s*(\\d{4}-\\d{2}-\\d{2})");
    static final Pattern P_CODE   = Pattern.compile("检查号[:：]\\s*(\\d{8,})");
    static final Pattern ROW = Pattern.compile(
            "^(.+?)\\s+(\\S+)\\s+(\\S+)\\s+([↓↑\\-])\\s+(.+)$");

    public static void main(String[] args) throws Exception {

        System.setOut(new PrintStream(
                new FileOutputStream(FileDescriptor.out), true, StandardCharsets.UTF_8));

        if (args.length == 0) {
            System.out.println("用法: java ... PromptBuilder <PDF路径>");
            return;
        }

        File f = new File(args[0]);
        if (!f.exists()) {
            System.out.println("找不到文件: " + args[0]);
            return;
        }

        String text;
        try (PDDocument doc = PDDocument.load(f)) {
            PDFTextStripper s = new PDFTextStripper();
            s.setSortByPosition(true);
            text = s.getText(doc);
        }

        // ---------- 基本信息 ----------
        String name = "", sex = "", age = "", unit = "", date = "", code = "";
        Matcher m1 = P_SEX_AGE.matcher(text);
        if (m1.find()) {
            name = m1.group(1).trim();
            sex = m1.group(2);
            age = m1.group(3);
        }
        Matcher m2 = P_UNIT.matcher(text);
        if (m2.find()) unit = m2.group(1).trim();
        Matcher m3 = P_DATE.matcher(text);
        if (m3.find()) date = m3.group(1);
        Matcher m4 = P_CODE.matcher(text);
        if (m4.find()) code = m4.group(1);

        if (name.isEmpty()) {
            name = f.getName().replaceAll("\\.pdf$", "").replaceAll("^\\d+", "");
        }

        // ---------- 检验项目 ----------
        List<String[]> items = new ArrayList<>();
        for (String line : text.split("\\R")) {
            Matcher m = ROW.matcher(line.trim());
            if (!m.matches()) continue;

            String g2 = m.group(2).trim();
            String g3 = m.group(3).trim();
            String item;
            String abbr;
            String value;
            String ref;
            String u;

            if (g2.matches("\\d+(\\.\\d+)?")) {
                // 一般检查类：项目 数值 单位 箭头 参考（体重指数、血压、脉搏）
                abbr = "";
                value = g2;
                u = g3;
                ref = m.group(5).trim();
            } else {
                // 化验类：项目 缩写 结果 箭头 参考 [单位]
                abbr = g2;
                value = g3;
                String refUnit = m.group(5).trim();
                int sp = refUnit.indexOf(' ');
                if (sp > 0) { ref = refUnit.substring(0, sp); u = refUnit.substring(sp + 1).trim(); }
                else { ref = refUnit; u = ""; }
            }

            item = m.group(1).trim();
            items.add(new String[]{item, abbr, value, m.group(4).trim(), ref, u});
        }

        long abnCount = items.stream().filter(r -> !r[3].equals("-")).count();

        // ---------- 拼提示词 ----------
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
        sb.append("- 套餐来源：").append(unit).append("\n");
        sb.append("- 检查号：").append(code).append("\n\n");

        sb.append("## 二、检验数据\n\n");
        sb.append("共 ").append(items.size()).append(" 项，其中异常 ").append(abnCount).append(" 项");
        sb.append("（↓ 表示低于参考范围，↑ 表示高于参考范围，- 表示正常）。\n\n");
        sb.append("| 项目 | 结果 | 提示 | 参考范围 | 单位 |\n");
        sb.append("|---|---|---|---|---|\n");
        for (String[] it : items) {
            sb.append("| ").append(it[0]).append(" | ").append(it[2]).append(" | ")
              .append(it[3]).append(" | ").append(it[4]).append(" | ").append(it[5]).append(" |\n");
        }
        sb.append("\n");

        sb.append("## 三、你的任务\n\n");
        sb.append("请输出一份给客户看的解读，结构如下：\n\n");

        sb.append("### 1. 总体印象（3 句话以内）\n");
        sb.append("说清整体情况：主要问题集中在哪个系统，需不需要重视。\n\n");

        sb.append("### 2. 需要关注的指标（按医学重要性排序）\n");
        sb.append("把异常项**按医学意义归类**，不要一个项目一段地罗列。比如：\n");
        sb.append("- 血脂异常：总胆固醇、甘油三酯、低密度脂蛋白都偏高 → 合并成一件事讲\n");
        sb.append("- 每一类要说清：这是什么问题、可能带来什么后果、严重程度如何\n\n");

        sb.append("### 3. 生活建议\n");
        sb.append("给 3-5 条**具体可执行**的建议。禁止出现“注意饮食”“适量运动”这类空话，\n");
        sb.append("要写成“每周吃 2 次深海鱼，每次 100 克左右”“每天快走 30 分钟，走到微微出汗”这种。\n\n");

        sb.append("### 4. 复查与就医建议\n");
        sb.append("区分三档：需要尽快复查的、可以 3-6 个月后复查的、出现什么情况必须去医院的。\n\n");

        sb.append("## 四、硬性要求\n\n");
        sb.append("1. **用大白话**：把“低密度脂蛋白胆固醇偏高”翻译成“血液里运胆固醇的坏车太多了，容易堵在血管壁上”。\n");
        sb.append("2. **不制造恐慌**：轻度异常要说清“很多人都有，不用紧张”。\n");
        sb.append("3. **不做诊断、不开药**：可以说“建议到心内科进一步评估”，绝不能写“你得了高血脂，需要吃他汀”。\n");
        sb.append("4. **不推荐具体药品和保健品品牌**。\n");
        sb.append("5. **结尾必须加这句**：本解读基于本次体检数据生成，仅供健康参考，不能替代医生诊断，具体诊疗请遵医嘱。\n");
        sb.append("6. 全文控制在 1200 字以内。\n");

        // ---------- 写文件 ----------
        Files.createDirectories(Paths.get(OUT_DIR));
        Path out = Paths.get(OUT_DIR, "AI解读输入_" + name + ".txt");
        Files.write(out, sb.toString().getBytes(StandardCharsets.UTF_8));

        System.out.println("受检者      : " + name + "（" + sex + " " + age + " 岁）");
        System.out.println("检验项目    : " + items.size() + " 项，异常 " + abnCount + " 项");
        System.out.println("提示词已生成: " + out);
        System.out.println("字数        : " + sb.length());
    }
}
