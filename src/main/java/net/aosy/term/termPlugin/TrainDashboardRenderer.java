package net.aosy.term.termPlugin;

import java.awt.Color;
import org.bukkit.entity.Player;
import org.bukkit.map.MapCanvas;
import org.bukkit.map.MapRenderer;
import org.bukkit.map.MapView;
import org.bukkit.map.MinecraftFont;
import org.jetbrains.annotations.NotNull;

public class TrainDashboardRenderer extends MapRenderer {

  private final TermPlugin plugin;

  public TrainDashboardRenderer(TermPlugin plugin) {
    super(true);
    this.plugin = plugin;
  }

  @Override
  public void render(@NotNull MapView map, @NotNull MapCanvas canvas,
                     @NotNull Player player) {
    // 背景を黒で塗りつぶし
    fillRect(canvas, 0, 0, 128, 128, Color.BLACK);

    // タイトル（白色 = §34;）
    String title = "== Kita-Senju Trains ==";
    int titleWidth = MinecraftFont.Font.getWidth(title);
    canvas.drawText((128 - titleWidth) / 2, 8, MinecraftFont.Font,
                    "§34;" + title);

    // ━━━━━━━━━━━━━━━━━━━━━━━━━━━━
    // 日比谷線セクション（中目黒方面＝下り）
    // ━━━━━━━━━━━━━━━━━━━━━━━━━━━━
    canvas.drawText(8, 28, MinecraftFont.Font, "§34;[Hibiya Line]");

    String hibiyaNext = plugin.getHibiyaNextTrain();
    if (hibiyaNext == null)
      hibiyaNext = "Loading...";
    // 遅延時は赤色（§44;）、平常時は白色（§34;）
    String hibiyaColor = plugin.isHibiyaDelayed() ? "§44;" : "§34;";
    canvas.drawText(12, 38, MinecraftFont.Font,
                    hibiyaColor + "Dn: " + hibiyaNext);

    // ━━━━━━━━━━━━━━━━━━━━━━━━━━━━
    // 東武線セクション（東武動物公園方面＝下り）
    // ━━━━━━━━━━━━━━━━━━━━━━━━━━━━
    canvas.drawText(8, 58, MinecraftFont.Font, "§34;[Tobu Line]");

    String tobuNext = plugin.getTobuNextTrain();
    if (tobuNext == null)
      tobuNext = "Loading...";
    // 遅延時は赤色（§44;）、平常時は白色（§34;）
    String tobuColor = plugin.isTobuDelayed() ? "§44;" : "§34;";
    canvas.drawText(12, 68, MinecraftFont.Font,
                    tobuColor + "Dn: " + tobuNext);

    // ━━━━━━━━━━━━━━━━━━━━━━━━━━━━
    // フッター（現在時刻）
    // ━━━━━━━━━━━━━━━━━━━━━━━━━━━━
    String time = java.time.LocalTime.now().format(
        java.time.format.DateTimeFormatter.ofPattern("HH:mm:ss"));
    canvas.drawText(80, 110, MinecraftFont.Font, "§34;" + time);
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
}
