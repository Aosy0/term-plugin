package net.aosy.term.termPlugin;

import org.bukkit.entity.Player;
import org.bukkit.map.MapCanvas;
import org.bukkit.map.MapRenderer;
import org.bukkit.map.MapView;
import org.bukkit.map.MinecraftFont;
import org.jetbrains.annotations.NotNull;

import java.awt.Color;

public class TrainDashboardRenderer extends MapRenderer {

    private final TermPlugin plugin;

    public TrainDashboardRenderer(TermPlugin plugin) {
        super(true);
        this.plugin = plugin;
    }

    @Override
    public void render(@NotNull MapView map, @NotNull MapCanvas canvas, @NotNull Player player) {
        // 背景を黒で塗りつぶし
        fillRect(canvas, 0, 0, 128, 128, Color.BLACK);

        // タイトル（白色 = §34;）
        canvas.drawText(8, 8, MinecraftFont.Font, "§34;Kita-Senju Trains");

        // ━━━━━━━━━━━━━━━━━━━━━━━━━━━━
        // 日比谷線セクション
        // ━━━━━━━━━━━━━━━━━━━━━━━━━━━━
        canvas.drawText(8, 28, MinecraftFont.Font, "§34;[Hibiya Line]");

        String hibiyaUp = plugin.getHibiyaNextTrain();
        if (hibiyaUp == null) hibiyaUp = "Loading...";
        canvas.drawText(12, 38, MinecraftFont.Font, "§34;Dn: " + hibiyaUp);

        // ━━━━━━━━━━━━━━━━━━━━━━━━━━━━
        // 千代田線セクション
        // ━━━━━━━━━━━━━━━━━━━━━━━━━━━━
        canvas.drawText(8, 58, MinecraftFont.Font, "§34;[Chiyoda Line]");

        String chiyodaUp = plugin.getChiyodaUpTrain();
        String chiyodaDown = plugin.getChiyodaDownTrain();
        if (chiyodaUp == null) chiyodaUp = "Loading...";
        if (chiyodaDown == null) chiyodaDown = "Loading...";

        canvas.drawText(12, 68, MinecraftFont.Font, "§34;Dn: " + chiyodaUp);
        canvas.drawText(12, 78, MinecraftFont.Font, "§34;Up: " + chiyodaDown);

        // ━━━━━━━━━━━━━━━━━━━━━━━━━━━━
        // フッター（現在時刻）
        // ━━━━━━━━━━━━━━━━━━━━━━━━━━━━
        String time = java.time.LocalTime.now()
                .format(java.time.format.DateTimeFormatter.ofPattern("HH:mm:ss"));
        canvas.drawText(80, 110, MinecraftFont.Font, "§34;" + time);
    }

    /**
     * 矩形を塗りつぶすヘルパーメソッド（DashboardRendererと同様）
     */
    private void fillRect(MapCanvas canvas, int x, int y, int w, int h, Color c) {
        for (int px = x; px < x + w; px++) {
            for (int py = y; py < y + h; py++) {
                if (0 <= px && px < 128 && 0 <= py && py < 128) {
                    canvas.setPixelColor(px, py, c);
                }
            }
        }
    }
}
