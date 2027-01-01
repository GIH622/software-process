package edu.course.library.config;

import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.security.SecureRandom;
import javax.imageio.ImageIO;
import org.springframework.stereotype.Component;

/**
 * 图形验证码（B3 / 防暴力破解）：生成 4 位随机字符并渲染为带干扰线/噪点的 PNG。
 * 答案由控制器存入服务端会话，一次一用；本组件只负责生成与渲染，不保存答案。
 */
@Component
public class CaptchaService {
    /** 去掉易混淆字符 0/O、1/I/l。 */
    private static final char[] CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789".toCharArray();
    private static final int CODE_LENGTH = 4;
    private static final int WIDTH = 120;
    private static final int HEIGHT = 40;
    private final SecureRandom random = new SecureRandom();

    /** 生成 4 位随机验证码（大写）。 */
    public String newCode() {
        StringBuilder sb = new StringBuilder(CODE_LENGTH);
        for (int i = 0; i < CODE_LENGTH; i++) sb.append(CHARS[random.nextInt(CHARS.length)]);
        return sb.toString();
    }

    /** 把验证码渲染为 PNG 字节流。 */
    public byte[] render(String code) {
        BufferedImage image = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        // 背景
        g.setColor(new Color(240, 246, 242));
        g.fillRect(0, 0, WIDTH, HEIGHT);
        // 干扰线
        for (int i = 0; i < 5; i++) {
            g.setColor(new Color(180 + random.nextInt(60), 190 + random.nextInt(50), 185 + random.nextInt(50)));
            g.drawLine(random.nextInt(WIDTH), random.nextInt(HEIGHT), random.nextInt(WIDTH), random.nextInt(HEIGHT));
        }
        // 字符逐个绘制，带轻微旋转与不同颜色
        Font font = new Font("SansSerif", Font.BOLD, 24);
        g.setFont(font);
        for (int i = 0; i < code.length(); i++) {
            g.setColor(new Color(30 + random.nextInt(60), 90 + random.nextInt(60), 80 + random.nextInt(50)));
            double angle = (random.nextDouble() - 0.5) * 0.5;
            g.rotate(angle, 18 + i * 24.0, HEIGHT / 2.0);
            g.drawString(String.valueOf(code.charAt(i)), 14 + i * 24, 28);
            g.rotate(-angle, 18 + i * 24.0, HEIGHT / 2.0);
        }
        // 噪点
        for (int i = 0; i < 40; i++) {
            g.setColor(new Color(150 + random.nextInt(80), 160 + random.nextInt(70), 155 + random.nextInt(70)));
            g.fillRect(random.nextInt(WIDTH), random.nextInt(HEIGHT), 2, 2);
        }
        g.dispose();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try {
            ImageIO.write(image, "PNG", out);
        } catch (IOException e) {
            throw new IllegalStateException("验证码图片渲染失败", e);
        }
        return out.toByteArray();
    }
}
