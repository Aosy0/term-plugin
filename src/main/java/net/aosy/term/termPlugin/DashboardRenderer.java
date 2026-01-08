package net.aosy.term.termPlugin;

import java.awt.Color;
import org.bukkit.entity.Player;
import org.bukkit.map.MapCanvas;
import org.bukkit.map.MapRenderer;
import org.bukkit.map.MapView;
import org.bukkit.map.MinecraftFont;
import org.jetbrains.annotations.NotNull;

public class DashboardRenderer extends MapRenderer {

  private final TermPlugin plugin;

  public DashboardRenderer(TermPlugin plugin) {
    super(true);
    this.plugin = plugin;
  }

  @Override
  public void render(@NotNull MapView map, @NotNull MapCanvas canvas,
                     @NotNull Player player) {

    // 背景
    fillRect(canvas, 0, 0, 128, 128, Color.BLACK);

    String title = "== IoT Dashboard ==";
    int titleWidth = MinecraftFont.Font.getWidth(title);
    canvas.drawText((128 - titleWidth) / 2, 8, MinecraftFont.Font,
                    "§34;" + title);

    // --- Indoor Data ---
    canvas.drawText(8, 22, MinecraftFont.Font, "§34;[Indoor]");
    double inTemp = plugin.getCurrentTemp();
    double inHum = plugin.getCurrentHum();
    int co2 = plugin.getCurrentCO2();

    canvas.drawText(12, 32, MinecraftFont.Font,
                    "§34;Temp: " + String.format("%.1f", inTemp) + " C");
    canvas.drawText(12, 42, MinecraftFont.Font,
                    "§34;Hum : " + String.format("%.1f", inHum) + " %");

    byte co2Color = 78; // 緑
    String co2Level = "Good";
    if (co2 > 1000) {
      co2Color = 74;
      co2Level = "Fair";
    }
    if (co2 > 1500) {
      co2Color = 18;
      co2Level = "Warning";
    }

    canvas.drawText(12, 52, MinecraftFont.Font,
                    "§34;CO2 : " + co2 + " ppm ("
                        + "§" + co2Color + ";" + co2Level + "§34;)");

    // --- Outdoor Data ---
    canvas.drawText(8, 70, MinecraftFont.Font, "§34;[Outdoor (Tokyo)]");
    String weatherText = plugin.getCurrentWeatherText();
    double outTemp = plugin.getOutdoorTemp();
    double outHum = plugin.getOutdoorHum();
    double feelsLike = plugin.getApparentTemp();

    canvas.drawText(12, 80, MinecraftFont.Font,
                    "§34;Condition: " + weatherText);
    canvas.drawText(12, 90, MinecraftFont.Font,
                    "§34;Temp: " + String.format("%.1f", outTemp) + " C (" +
                        String.format("%.1f", feelsLike) + ")");
    canvas.drawText(12, 100, MinecraftFont.Font,
                    "§34;Hum : " + String.format("%.1f", outHum) + " %");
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
