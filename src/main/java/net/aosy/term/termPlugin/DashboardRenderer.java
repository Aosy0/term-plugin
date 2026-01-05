package net.aosy.term.termPlugin;

import org.bukkit.entity.Player;
import org.bukkit.map.*;
import java.awt.Color;
import org.jetbrains.annotations.NotNull;

public class DashboardRenderer extends MapRenderer {

    private final TermPlugin plugin;

    public DashboardRenderer(TermPlugin plugin) {
        super(true);
        this.plugin = plugin;
    }

    @Override
    public void render(@NotNull MapView map, @NotNull MapCanvas canvas, @NotNull Player player) {
        // 背景を黒で塗りつぶし
        for (int x = 0; x < 128; x++) {
            for (int y = 0; y < 128; y++) {
                canvas.setPixelColor(x, y, Color.BLACK);
            }
        }

        // データの取得
        double temp = plugin.getCurrentTemp();
        double hum = plugin.getCurrentHum();
        int co2 = plugin.getCurrentCO2();

        canvas.drawText(10, 10, MinecraftFont.Font, "== IoT Dashboard ==");

        // CO2表示と色の決定
        Color co2Color = Color.GREEN;
        String co2Level = "Good";
        if (co2 > 1000) {
            co2Color = Color.YELLOW;
            co2Level = "Fair";
        }
        if (co2 > 1500) {
            co2Color = Color.RED;
            co2Level = "Warning";
        }

        // 温湿度表示
        canvas.drawText(10, 50, MinecraftFont.Font, "Temp: " + String.format("%.1f", temp) + " C");
        canvas.drawText(10, 70, MinecraftFont.Font, "Hum : " + String.format("%.1f", hum) + " %");
        canvas.drawText(10, 30, MinecraftFont.Font, "CO2: " + co2 + " ppm (" + co2Level + ")");

//        // グラフ描画 (CO2濃度バー)
//        int barLength = Math.min(100, co2 / 20);
//        for (int x = 0; x < barLength; x++) {
//            for (int y = 0; y < 5; y++) {
//                // 修正: ここでも setPixelColor を使用
//                canvas.setPixelColor(10 + x, 90 + y, co2Color);
//            }
//        }

        // 枠線
        for (int x = 0; x < 100; x++) {
            canvas.setPixelColor(10 + x, 95, Color.GRAY);
        }
    }
}
