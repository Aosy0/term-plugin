package net.aosy.term.termPlugin;

import org.bukkit.entity.Player;
import org.bukkit.map.*;
import org.jetbrains.annotations.NotNull;

import java.awt.Color;

public class DashboardRenderer extends MapRenderer {

    private final TermPlugin plugin;

    public DashboardRenderer(TermPlugin plugin) {
        super(true);
        this.plugin = plugin;
    }

    @Override
    public void render(@NotNull MapView map, @NotNull MapCanvas canvas, @NotNull Player player) {

        // 背景
        fillRect(canvas, 0, 0, 128, 128, Color.BLACK);

        // データ
        double temp = plugin.getCurrentTemp();
        double hum = plugin.getCurrentHum();
        int co2 = plugin.getCurrentCO2();

        // 天気（同期はしないが表示はする）
        String weatherText = plugin.getCurrentWeatherText(); // 例: "Clear/Cloudy"
        TermPlugin.WeatherKind kind = plugin.getCurrentWeatherKind();

        // ※ drawTextの色指定は「§<数字>;」が必要（";"がないと例外）
        canvas.drawText(8, 8, MinecraftFont.Font, "§34;== IoT Dashboard ==");

        canvas.drawText(8, 28, MinecraftFont.Font, "§34;Temp: " + String.format("%.1f", temp) + " C");
        canvas.drawText(8, 40, MinecraftFont.Font, "§34;Hum : " + String.format("%.1f", hum) + " %");

        byte co2Color = 78; // 緑（あなたの既存コード準拠）
        String co2Level = "Good";
        if (co2 > 1000) { co2Color = 74; co2Level = "Fair"; }
        if (co2 > 1500) { co2Color = 18; co2Level = "Warning"; }

        canvas.drawText(8, 52, MinecraftFont.Font,
                "§34;CO2: " + co2 + " ppm (" + "§" + co2Color + ";" + co2Level + "§34;)");

        // 天気テキスト
        canvas.drawText(8, 70, MinecraftFont.Font, "§34;Weather: " + weatherText);

        // 天気アイコン（右上に表示）
        drawWeatherIcon(canvas, 100, 8, kind);
    }

    private void fillRect(MapCanvas canvas, int x, int y, int w, int h, Color c) {
        for (int px = x; px < x + w; px++) {
            for (int py = y; py < y + h; py++) {
                if (0 <= px && px < 128 && 0 <= py && py < 128) {
                    canvas.setPixelColor(px, py, c);
                }
            }
        }
    }

    /**
     * 16x16の簡易アイコン。'#'が塗るピクセル。
     */
    private void drawIcon16(MapCanvas canvas, int x, int y, String[] pattern, Color fg) {
        for (int row = 0; row < 16; row++) {
            String line = pattern[row];
            for (int col = 0; col < 16; col++) {
                if (line.charAt(col) == '#') {
                    canvas.setPixelColor(x + col, y + row, fg);
                }
            }
        }
    }

    private void drawWeatherIcon(MapCanvas canvas, int x, int y, TermPlugin.WeatherKind kind) {
        // 枠（任意）
        fillRect(canvas, x - 1, y - 1, 18, 18, new Color(30, 30, 30));
        fillRect(canvas, x, y, 16, 16, Color.BLACK);

        switch (kind) {
            case THUNDER -> drawIcon16(canvas, x, y, ICON_THUNDER, Color.YELLOW);
            case RAIN -> {
                drawIcon16(canvas, x, y, ICON_CLOUD, new Color(180, 180, 180));
                drawIcon16(canvas, x, y, ICON_RAIN, new Color(80, 160, 255));
            }
            case CLOUDY -> drawIcon16(canvas, x, y, ICON_CLOUD, new Color(180, 180, 180));
            case CLEAR -> drawIcon16(canvas, x, y, ICON_SUN, new Color(255, 210, 0));
            default -> drawIcon16(canvas, x, y, ICON_UNKNOWN, new Color(255, 255, 255));
        }
    }

    // ---- 16x16 patterns ----
    private static final String[] ICON_SUN = {
            "...#............",
            ".#...#..........",
            "..###...........",
            "#.###.#.........",
            "..###...........",
            ".#...#..........",
            "...#............",
            "................",
            "................",
            "................",
            "................",
            "................",
            "................",
            "................",
            "................",
            "................"
    };

    private static final String[] ICON_CLOUD = {
            "................",
            "................",
            ".....######.....",
            "...##########...",
            "..############..",
            "..############..",
            ".##############.",
            ".##############.",
            ".##############.",
            "..############..",
            "..############..",
            "...##########...",
            "....########....",
            "................",
            "................",
            "................"
    };

    private static final String[] ICON_RAIN = {
            "................",
            "................",
            "................",
            "....#....#....#.",
            ".....#....#.....",
            "....#....#....#.",
            ".....#....#.....",
            "....#....#....#.",
            ".....#....#.....",
            "....#....#....#.",
            "................",
            "................",
            "................",
            "................",
            "................",
            "................"
    };

    private static final String[] ICON_THUNDER = {
            "................",
            ".......##.......",
            "......###.......",
            ".....###........",
            "....###.........",
            "...###..........",
            "..###...........",
            "..####..........",
            "....###.........",
            ".....###........",
            "......###.......",
            ".......###......",
            "........##......",
            "................",
            "................",
            "................"
    };

    private static final String[] ICON_UNKNOWN = {
            "................",
            ".....######.....",
            "....########....",
            "...##......##...",
            "...##..##..##...",
            ".......##.......",
            "......##........",
            ".....##.........",
            ".....##.........",
            "................",
            ".....##.........",
            ".....##.........",
            "................",
            "................",
            "................",
            "................"
    };
}
