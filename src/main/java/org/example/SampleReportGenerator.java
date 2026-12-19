package org.example;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType0Font;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.rendering.PDFRenderer;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * 生成一份「脱敏示例体检报告」，用于仓库演示与新人跑通流程。
 *
 * 为什么是「重新生成」而不是「把原报告涂黑」：
 *   PDF 里被矩形盖住的文字，文字层仍然存在，用阅读器全选复制就能读出来，
 *   这不算脱敏。本类用完全虚构的数据重绘一份，原件一个字都不进来。
 *
 * 输出：samples/示例体检报告_脱敏.pdf
 */
public class SampleReportGenerator {

    static final String FONT_PATH = "C:\\Windows\\Fonts\\simhei.ttf";
    static final String OUT_DIR = "samples";
    static final String OUT_NAME = "示例体检报告_脱敏.pdf";

    /** 表头 */
    static final String[] HEAD = {"项目名称", "结果", "提示", "参考范围", "单位"};

    /** 列宽（合计 = 页面可用宽度 495） */
    static final float[] COL_W = {150, 70, 40, 140, 95};

    /** 虚构检验数据：项目, 结果, 提示, 参考范围, 单位 */
    static final String[][] ROWS = {
            {"身高", "162", "-", "-", "cm"},
            {"体重", "69.5", "-", "-", "kg"},
            {"体重指数", "26.5", "↑", "18.5-23.9", "kg/m2"},
            {"收缩压", "142", "↑", "90-139", "mmHg"},
            {"舒张压", "88", "-", "60-89", "mmHg"},
            {"脉搏", "78", "-", "60-100", "次/分"},
            {"白细胞计数", "6.20", "-", "4.00-10.00", "10^9/L"},
            {"红细胞计数", "4.10", "-", "3.50-5.00", "10^12/L"},
            {"血红蛋白", "118", "↓", "120-150", "g/L"},
            {"平均红细胞体积", "78.5", "↓", "82.0-100.0", "fL"},
            {"血小板计数", "210", "-", "100-300", "10^9/L"},
            {"空腹血糖", "7.80", "↑", "3.90-6.10", "mmol/L"},
            {"糖化血红蛋白", "6.90", "↑", "4.0-6.0", "%"},
            {"总胆固醇", "6.20", "↑", "3.10-5.70", "mmol/L"},
            {"甘油三酯", "2.35", "↑", "0.40-1.70", "mmol/L"},
            {"高密度脂蛋白胆固醇", "1.05", "↓", "1.16-1.55", "mmol/L"},
            {"低密度脂蛋白胆固醇", "4.10", "↑", "0.00-3.60", "mmol/L"},
            {"丙氨酸氨基转移酶", "52", "↑", "7-40", "U/L"},
            {"天门冬氨酸氨基转移酶", "38", "↑", "13-35", "U/L"},
            {"血清肌酐", "68", "-", "41-81", "umol/L"},
            {"血尿酸", "428", "↑", "155-357", "umol/L"},
            {"尿糖", "+1", "↑", "阴性", "-"},
            {"尿蛋白", "阴性", "-", "阴性", "-"},
            {"癌胚抗原", "2.10", "-", "0.00-5.00", "ng/mL"},
            {"促甲状腺激素", "2.35", "-", "0.27-4.20", "mIU/L"},
    };

    /** 虚构基本信息：标签, 值, 标签, 值 */
    static final String[][] INFO = {
            {"姓名", "张××", "性别", "女"},
            {"年龄", "45 岁", "检查号", "0000000000"},
            {"体检日期", "2026-01-01", "套餐", "示例套餐"},
    };

    public static void main(String[] args) throws IOException {

        Files.createDirectories(Path.of(OUT_DIR));
        Path out = Path.of(OUT_DIR, OUT_NAME);

        try (PDDocument doc = new PDDocument()) {

            PDPage page = new PDPage(PDRectangle.A4);
            doc.addPage(page);

            PDFont font = PDType0Font.load(doc, new File(FONT_PATH));

            float left = 50;
            float y = PDRectangle.A4.getHeight() - 60;

            try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {

                // ---------- 标题 ----------
                String title = "健 康 体 检 报 告";
                float tw = width(font, 20, title);
                text(cs, font, 20, (PDRectangle.A4.getWidth() - tw) / 2, y, title);
                y -= 26;

                String sub = "（示例数据 · 非真实患者 · 已脱敏）";
                float sw = width(font, 9, sub);
                text(cs, font, 9, (PDRectangle.A4.getWidth() - sw) / 2, y, sub);
                y -= 30;

                // ---------- 基本信息 ----------
                for (String[] row : INFO) {
                    text(cs, font, 10, left, y, row[0] + "：");
                    text(cs, font, 10, left + 60, y, row[1]);
                    text(cs, font, 10, left + 200, y, row[2] + "：");
                    text(cs, font, 10, left + 260, y, row[3]);
                    y -= 20;
                }

                y -= 10;

                // ---------- 表头 ----------
                float tableTop = y;
                float headH = 22;
                fillRect(cs, left, y - headH, totalWidth(), headH, 0.93f);
                drawRow(cs, font, 9, left, y - 15, HEAD, true);
                y -= headH;

                // 表头下边线
                hline(cs, left, y, totalWidth());

                // ---------- 数据行 ----------
                float rowH = 18;
                for (String[] r : ROWS) {
                    if (y - rowH < 80) {
                        break;   // 留出页脚空间，示例数据一页足够
                    }
                    y -= rowH;
                    drawRow(cs, font, 9, left, y + 5, r, false);
                    hline(cs, left, y, totalWidth(), 0.85f);
                }

                // ---------- 表格竖线 ----------
                vline(cs, left, tableTop, y);
                float cx = left;
                for (float w : COL_W) {
                    cx += w;
                    vline(cs, cx, tableTop, y);
                }

                // ---------- 页脚 ----------
                float fy = 58;
                text(cs, font, 8, left, fy,
                        "说明：本报告为开源仓库演示用的虚构数据，不对应任何真实个人。");
                text(cs, font, 8, left, fy - 12,
                        "字段结构与真实体检报告一致，可用于验证解析与解读流程。");
            }

            doc.save(out.toFile());
        }

        System.out.println("已生成: " + out.toAbsolutePath());

        // 顺便渲染一张预览图，便于人工核对版式（不入库）
        try (PDDocument doc = PDDocument.load(out.toFile())) {
            BufferedImage img = new PDFRenderer(doc).renderImageWithDPI(0, 130);
            Path png = Path.of(OUT_DIR, "_preview.png");
            ImageIO.write(img, "png", png.toFile());
            System.out.println("预览图: " + png.toAbsolutePath());
        }
    }

    // ================= 绘图小工具 =================

    static float totalWidth() {
        float t = 0;
        for (float w : COL_W) t += w;
        return t;
    }

    static void text(PDPageContentStream cs, PDFont font, float size,
                     float x, float y, String s) throws IOException {
        if (s == null || s.isEmpty()) return;
        cs.beginText();
        cs.setFont(font, size);
        cs.newLineAtOffset(x, y);
        cs.showText(s);
        cs.endText();
    }

    static float width(PDFont font, float size, String s) throws IOException {
        return font.getStringWidth(s) / 1000f * size;
    }

    static void drawRow(PDPageContentStream cs, PDFont font, float size,
                        float left, float baseline, String[] cells, boolean bold) throws IOException {
        float x = left;
        for (int i = 0; i < cells.length; i++) {
            String cell = cells[i];
            if (cell == null) cell = "";
            text(cs, font, size, x + 5, baseline, cell);
            x += COL_W[i];
        }
    }

    static void fillRect(PDPageContentStream cs, float x, float y,
                         float w, float h, float gray) throws IOException {
        cs.setNonStrokingColor(gray, gray, gray);
        cs.addRect(x, y, w, h);
        cs.fill();
        cs.setNonStrokingColor(0f, 0f, 0f);
    }

    static void hline(PDPageContentStream cs, float x, float y, float w) throws IOException {
        hline(cs, x, y, w, 0f);
    }

    static void hline(PDPageContentStream cs, float x, float y, float w, float gray) throws IOException {
        cs.setStrokingColor(gray, gray, gray);
        cs.setLineWidth(0.6f);
        cs.moveTo(x, y);
        cs.lineTo(x + w, y);
        cs.stroke();
    }

    static void vline(PDPageContentStream cs, float x, float top, float bottom) throws IOException {
        cs.setStrokingColor(0f, 0f, 0f);
        cs.setLineWidth(0.6f);
        cs.moveTo(x, top);
        cs.lineTo(x, bottom);
        cs.stroke();
    }
}
