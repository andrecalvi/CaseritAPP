import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import javax.imageio.ImageIO;

public class Diagrama {

    static final Color INK = new Color(20, 36, 27);
    static final Color FOREST = new Color(15, 61, 46);
    static final Color ACCENT = new Color(226, 102, 58);
    static final Color LINE = new Color(120, 136, 126);
    static final Color HEAD = new Color(232, 240, 233);
    static final Color HEAD_INTERFACE = new Color(253, 237, 229);
    static final Color CANVAS = new Color(250, 250, 247);

    static Font title = new Font("SansSerif", Font.BOLD, 21);
    static Font stereo = new Font("SansSerif", Font.ITALIC, 16);
    static Font member = new Font("SansSerif", Font.PLAIN, 16);
    static Font note = new Font("SansSerif", Font.ITALIC, 15);
    static Font label = new Font("SansSerif", Font.PLAIN, 15);

    static class Box {
        String name;
        String stereotype;
        String caption;
        String[] attributes;
        String[] methods;
        int x, y, w, h;
        int headHeight;

        Box(String name, String stereotype, String caption, String[] attributes, String[] methods, int x, int y, int w) {
            this.name = name;
            this.stereotype = stereotype;
            this.caption = caption;
            this.attributes = attributes;
            this.methods = methods;
            this.x = x;
            this.y = y;
            this.w = w;
            this.headHeight = 40 + (stereotype == null ? 0 : 24) + (caption == null ? 0 : 24);
            this.h = headHeight + 14 + attributes.length * 26 + 14 + methods.length * 26 + 10;
        }

        int cx() { return x + w / 2; }
        int bottom() { return y + h; }
        int right() { return x + w; }

        void draw(Graphics2D pen) {
            pen.setColor(new Color(0, 0, 0, 28));
            pen.fillRoundRect(x + 5, y + 6, w, h, 14, 14);
            pen.setColor(Color.WHITE);
            pen.fillRoundRect(x, y, w, h, 14, 14);
            pen.setColor(stereotype == null ? HEAD : HEAD_INTERFACE);
            pen.fillRoundRect(x, y, w, headHeight, 14, 14);
            pen.fillRect(x, y + headHeight - 14, w, 14);
            pen.setColor(FOREST);
            pen.setStroke(new BasicStroke(2.2f));
            pen.drawRoundRect(x, y, w, h, 14, 14);
            pen.drawLine(x, y + headHeight, right(), y + headHeight);

            int cursor = y + 26;
            if (stereotype != null) {
                centered(pen, stereotype, cx(), cursor, stereo, FOREST);
                cursor += 24;
            }
            centered(pen, name, cx(), cursor, title, INK);
            cursor += 24;
            if (caption != null) centered(pen, caption, cx(), cursor, note, LINE);

            int line = y + headHeight + 26;
            pen.setFont(member);
            for (String attribute : attributes) {
                pen.setColor(INK);
                pen.drawString(attribute, x + 18, line);
                line += 26;
            }
            line += 2;
            pen.setColor(new Color(225, 230, 222));
            pen.setStroke(new BasicStroke(1.4f));
            pen.drawLine(x + 10, line - 20, right() - 10, line - 20);
            for (String method : methods) {
                pen.setColor(FOREST);
                pen.drawString(method, x + 18, line);
                line += 26;
            }
        }
    }

    static void tag(Graphics2D pen, String text, int cx, int cy, Color color) {
        pen.setFont(label);
        int width = pen.getFontMetrics().stringWidth(text);
        pen.setColor(CANVAS);
        pen.fillRoundRect(cx - width / 2 - 10, cy - 18, width + 20, 26, 8, 8);
        pen.setColor(color);
        pen.drawString(text, cx - width / 2, cy);
    }

    static void centered(Graphics2D pen, String text, int cx, int baseline, Font font, Color color) {
        pen.setFont(font);
        pen.setColor(color);
        int width = pen.getFontMetrics().stringWidth(text);
        pen.drawString(text, cx - width / 2, baseline);
    }

    public static void main(String[] args) throws Exception {
        int width = 2320;
        int height = 1980;
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D pen = image.createGraphics();
        pen.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        pen.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        pen.setColor(CANVAS);
        pen.fillRect(0, 0, width, height);

        centered(pen, "Caserit · diagrama de clases del núcleo", width / 2, 62,
                new Font("SansSerif", Font.BOLD, 34), INK);
        centered(pen, "Las reglas del negocio viven en Market y no conocen Android, HTTP ni SQL",
                width / 2, 98, new Font("SansSerif", Font.PLAIN, 19), LINE);

        List<Box> boxes = new ArrayList<>();

        Box connected = new Box("ConnectedMarket", null, "aplicación Android",
                new String[]{"- prefs: SharedPreferences", "- local: Market", "+ url: String", "+ remote: Boolean"},
                new String[]{"+ load(): JSONObject", "+ signIn(correo, clave): JSONObject",
                        "+ action(comando, args): JSONObject", "+ upload(bytes): String"},
                150, 150, 640);
        boxes.add(connected);

        Box server = new Box("ApiServer", null, "servidor en la laptop",
                new String[]{"- storage: MarketPersistence", "- market: Market", "- sessions: Map<String, Session>"},
                new String[]{"+ start()", "+ close()", "- handle(peticion)", "- verifyStoredImage(comando, args)"},
                1500, 150, 680);
        boxes.add(server);

        Box market = new Box("Market", null, "dominio compartido",
                new String[]{"- persistence: MarketPersistence", "- state: JSONObject"},
                new String[]{"+ load(): JSONObject", "+ registerAccount(nombre, correo, rol, clave): String",
                        "+ sessionAction(usuarioId, comando, args): JSONObject",
                        "+ sessionView(usuarioId): JSONObject", "+ published(negocio): Boolean",
                        "- execute(estado, usuario, comando, args)", "- placeOrder(estado, usuario, args)"},
                740, 620, 840);
        boxes.add(market);

        Box persistence = new Box("MarketPersistence", "«interface»", null,
                new String[]{},
                new String[]{"+ read(): String?", "+ write(valor: String)"},
                860, 1060, 600);
        boxes.add(persistence);

        Box phone = new Box("PhonePersistence", null, "archivo del celular",
                new String[]{"- file: AtomicFile"},
                new String[]{"+ read(): String?", "+ write(valor)"},
                140, 1380, 440);
        boxes.add(phone);

        Box disk = new Box("Disk", null, "archivo JSON",
                new String[]{"- file: Path"},
                new String[]{"+ read(): String", "+ write(valor)"},
                650, 1380, 400);
        boxes.add(disk);

        Box postgres = new Box("PostgresPersistence", null, "base PostgreSQL",
                new String[]{"- settings: DatabaseSettings", "- link: Connection"},
                new String[]{"+ read(): String", "+ write(valor)", "+ close()",
                        "- createSchema(conexion)", "- syncViews(conexion, estado)"},
                1120, 1380, 620);
        boxes.add(postgres);

        Box settings = new Box("DatabaseSettings", null, null,
                new String[]{"+ url: String", "+ user: String", "+ password: String"},
                new String[]{"+ load(carpeta)"},
                1810, 1380, 380);
        boxes.add(settings);

        pen.setStroke(new BasicStroke(2.2f));
        dashed(pen, connected.right(), connected.y + 70, server.x, server.y + 70, LINE);
        tag(pen, "HTTP · Wi-Fi", (connected.right() + server.x) / 2, connected.y + 70, LINE);

        association(pen, connected.cx() + 60, connected.bottom(), market.x + 120, market.y, "usa en modo local");
        association(pen, server.cx() - 60, server.bottom(), market.right() - 120, market.y, "valida y ejecuta");
        aggregation(pen, market.cx(), market.bottom(), persistence.cx(), persistence.y, "guarda y lee");

        implement(pen, phone.cx(), phone.y, persistence.x + 70, persistence.bottom());
        implement(pen, disk.cx(), disk.y, persistence.cx(), persistence.bottom());
        implement(pen, postgres.cx(), postgres.y, persistence.right() - 70, persistence.bottom());
        association(pen, postgres.right(), postgres.y + 90, settings.x, settings.y + 90, null);

        for (Box box : boxes) box.draw(pen);

        legend(pen, 150, 1680);

        pen.dispose();
        ImageIO.write(image, "png", new File(args[0]));
        System.out.println("diagrama listo: " + args[0]);
    }

    static void dashed(Graphics2D pen, int x1, int y1, int x2, int y2, Color color) {
        pen.setColor(color);
        pen.setStroke(new BasicStroke(2.2f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER, 10f, new float[]{10f, 8f}, 0f));
        pen.drawLine(x1, y1, x2, y2);
        pen.setStroke(new BasicStroke(2.2f));
    }

    static void association(Graphics2D pen, int x1, int y1, int x2, int y2, String text) {
        pen.setColor(LINE);
        pen.setStroke(new BasicStroke(2.2f));
        pen.drawLine(x1, y1, x2, y2);
        openArrow(pen, x1, y1, x2, y2);
        if (text != null) tag(pen, text, (x1 + x2) / 2, (y1 + y2) / 2 - 8, LINE);
    }

    static void aggregation(Graphics2D pen, int x1, int y1, int x2, int y2, String text) {
        pen.setColor(FOREST);
        pen.setStroke(new BasicStroke(2.4f));
        pen.drawLine(x1, y1 + 18, x2, y2);
        Path2D diamond = new Path2D.Double();
        diamond.moveTo(x1, y1);
        diamond.lineTo(x1 - 12, y1 + 18);
        diamond.lineTo(x1, y1 + 36);
        diamond.lineTo(x1 + 12, y1 + 18);
        diamond.closePath();
        pen.fill(diamond);
        openArrow(pen, x1, y1, x2, y2);
        if (text != null) tag(pen, text, (x1 + x2) / 2 + 95, (y1 + y2) / 2, FOREST);
    }

    static void implement(Graphics2D pen, int x1, int y1, int x2, int y2) {
        double angle = Math.atan2(y2 - y1, x2 - x1);
        int size = 22;
        double baseX = x2 - size * Math.cos(angle);
        double baseY = y2 - size * Math.sin(angle);
        dashed(pen, x1, y1, (int) baseX, (int) baseY, ACCENT);
        Path2D triangle = new Path2D.Double();
        triangle.moveTo(x2, y2);
        triangle.lineTo(baseX - 11 * Math.sin(angle), baseY + 11 * Math.cos(angle));
        triangle.lineTo(baseX + 11 * Math.sin(angle), baseY - 11 * Math.cos(angle));
        triangle.closePath();
        pen.setColor(Color.WHITE);
        pen.fill(triangle);
        pen.setColor(ACCENT);
        pen.setStroke(new BasicStroke(2.2f));
        pen.draw(triangle);
    }

    static void openArrow(Graphics2D pen, int x1, int y1, int x2, int y2) {
        double angle = Math.atan2(y2 - y1, x2 - x1);
        int size = 16;
        pen.drawLine(x2, y2, (int) (x2 - size * Math.cos(angle - 0.4)), (int) (y2 - size * Math.sin(angle - 0.4)));
        pen.drawLine(x2, y2, (int) (x2 - size * Math.cos(angle + 0.4)), (int) (y2 - size * Math.sin(angle + 0.4)));
    }

    static void legend(Graphics2D pen, int x, int y) {
        int w = 600;
        int h = 272;
        pen.setColor(Color.WHITE);
        pen.fillRoundRect(x, y, w, h, 14, 14);
        pen.setColor(LINE);
        pen.setStroke(new BasicStroke(1.8f));
        pen.drawRoundRect(x, y, w, h, 14, 14);
        centered(pen, "Cómo se lee el diagrama", x + w / 2, y + 36, new Font("SansSerif", Font.BOLD, 19), INK);

        pen.setFont(label);
        int line = y + 86;
        pen.setColor(ACCENT);
        dashed(pen, x + 30, line - 5, x + 110, line - 5, ACCENT);
        Path2D triangle = new Path2D.Double();
        triangle.moveTo(x + 128, line - 5);
        triangle.lineTo(x + 110, line - 14);
        triangle.lineTo(x + 110, line + 4);
        triangle.closePath();
        pen.setColor(Color.WHITE);
        pen.fill(triangle);
        pen.setColor(ACCENT);
        pen.draw(triangle);
        pen.setColor(INK);
        pen.drawString("implementa la interfaz", x + 150, line);

        line += 44;
        pen.setColor(FOREST);
        pen.setStroke(new BasicStroke(2.4f));
        pen.drawLine(x + 42, line - 5, x + 128, line - 5);
        Path2D diamond = new Path2D.Double();
        diamond.moveTo(x + 30, line - 5);
        diamond.lineTo(x + 42, line - 14);
        diamond.lineTo(x + 54, line - 5);
        diamond.lineTo(x + 42, line + 4);
        diamond.closePath();
        pen.fill(diamond);
        pen.setColor(INK);
        pen.drawString("contiene (el rombo marca quién contiene)", x + 150, line);

        line += 44;
        pen.setColor(LINE);
        pen.drawLine(x + 30, line - 5, x + 128, line - 5);
        openArrow(pen, x + 30, line - 5, x + 128, line - 5);
        pen.setColor(INK);
        pen.drawString("usa / depende de", x + 150, line);

        line += 44;
        pen.setColor(INK);
        pen.drawString("-  privado        +  público        «interface»  contrato", x + 30, line);
        line += 32;
        pen.setColor(LINE);
        pen.setFont(note);
        pen.drawString("Arriba los atributos, abajo los métodos.", x + 30, line);
    }
}
