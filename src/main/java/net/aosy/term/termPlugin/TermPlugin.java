package net.aosy.term.termPlugin;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.plugin.java.JavaPlugin;
import org.jetbrains.annotations.NotNull;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

public final class TermPlugin extends JavaPlugin implements CommandExecutor {

    // 変更点1: メッセージ全文ではなく「天気の種類だけ」を覚える変数にする
    private String lastWeatherText = "";

    @Override
    public void onEnable() {
        getLogger().info("Weather Plugin Enabled!");
        getCommand("checkweather").setExecutor(this);

        Bukkit.getScheduler().runTaskTimerAsynchronously(this, () -> {
            fetchAndBroadcastWeather(true);
        }, 0L, 6000L);
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String[] args) {
        if (label.equalsIgnoreCase("checkweather")) {
            sender.sendMessage("§7[System] 東京の天気を手動で取得中...");
            Bukkit.getScheduler().runTaskAsynchronously(this, () -> {
                fetchAndBroadcastWeather(false);
            });
            return true;
        }
        return false;
    }

    private void fetchAndBroadcastWeather(boolean isAuto) {
        try {
            String url = "https://api.open-meteo.com/v1/forecast?latitude=35.6895&longitude=139.6917&current=temperature_2m,weather_code&timezone=Asia%2FTokyo";

            HttpClient client = HttpClient.newHttpClient();
            HttpRequest request = HttpRequest.newBuilder().uri(URI.create(url)).build();
            HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());

            JsonObject json = JsonParser.parseString(response.body()).getAsJsonObject();
            JsonObject current = json.getAsJsonObject("current");

            double temp = current.get("temperature_2m").getAsDouble();
            int weatherCode = current.get("weather_code").getAsInt();

            boolean isRaining = false;
            boolean isThundering = false;
            String weatherText;

            if (weatherCode <= 3) {
                weatherText = "Clear/Cloudy";
            } else if (weatherCode >= 95) {
                weatherText = "Thunderstorm";
                isRaining = true;
                isThundering = true;
            } else if (weatherCode >= 51) {
                weatherText = "Rain/Snow";
                isRaining = true;
            } else {
                weatherText = "Other (" + weatherCode + ")";
            }

            // 表示用メッセージを作る（気温を含める）
            String fullMessage = String.format("Tokyo: %s, Temp: %.1fC", weatherText, temp);

            // --- 変更点2: 判定ロジックの修正 ---
            // 自動実行かつ、「天気の種類(weatherText)」が前回と同じなら無視する
            // (気温が変わっていても、天気名が同じなら無視される)
            if (isAuto && weatherText.equals(lastWeatherText)) {
                // コンソールログもここを消せば出なくなります
                // getLogger().info("[Skip] 天気変更なし: " + fullMessage);
                return;
            }

            // 新しい天気の種類を記憶
            lastWeatherText = weatherText;

            boolean finalIsRaining = isRaining;
            boolean finalIsThundering = isThundering;

            Bukkit.getScheduler().runTask(this, () -> {
                org.bukkit.World world = Bukkit.getWorld("world");
                if (world != null) {
                    world.setStorm(finalIsRaining);
                    world.setThundering(finalIsThundering);
                    world.setWeatherDuration(6000 + 100);

                    // 手動実行、または天気が変わったときだけ表示される
                    Bukkit.broadcastMessage("§b[WeatherSync] §f" + fullMessage);
                    if (isAuto) {
                        Bukkit.broadcastMessage("§7→ (自動更新) 天気が変わりました。");
                    }
                }
            });

        } catch (Exception e) {
            getLogger().warning("天気取得エラー: " + e.getMessage());
        }
    }
}
