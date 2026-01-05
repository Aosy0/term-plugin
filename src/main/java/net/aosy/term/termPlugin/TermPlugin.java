package net.aosy.term.termPlugin;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.map.MapView;
import org.bukkit.plugin.java.JavaPlugin;
import org.jetbrains.annotations.NotNull;
import java.net.URI;
import java.net.http.*;

public final class TermPlugin extends JavaPlugin implements CommandExecutor {

    private String lastWeatherText = "";
    private int lastCO2 = 0;
    private int currentCO2 = 0;
    private double currentTemp = 0.0;
    private double currentHum = 0.0;

    public int getCurrentCO2() { return currentCO2; }
    public double getCurrentTemp() { return currentTemp; }
    public double getCurrentHum() { return currentHum; }

    // Node-REDのIPと、新しく作成したパスを指定
    private static final String NODE_RED_SENSOR_API = "https://nodered.aosy-minipc.theworkpc.com/minecraft/sensor";
    // または Cloudflare Tunnel使用の場合
    // private static final String NODE_RED_SENSOR_API = "https://mqtt.aosy.f5.si/minecraft/sensor";

    @Override
    public void onEnable() {
        getLogger().info("Weather & Sensor Plugin Enabled!");

        var weatherCommand = getCommand("checkweather");
        if (weatherCommand != null) {
            weatherCommand.setExecutor(this);
        }

        var sensorCommand = getCommand("checksensor");
        if (sensorCommand != null) {
            sensorCommand.setExecutor(this);
        }

        // 天気取得（5分ごと）
        Bukkit.getScheduler().runTaskTimerAsynchronously(this,
                () -> fetchAndBroadcastWeather(true), 0L, 6000L);

        // センサーデータ取得（30秒ごと）
        Bukkit.getScheduler().runTaskTimerAsynchronously(this,
                () -> fetchAndBroadcastSensor(true), 100L, 600L);

        getCommand("getdashboard").setExecutor(this);
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command,
                             @NotNull String label, @NotNull String[] args) {
        if (label.equalsIgnoreCase("checkweather")) {
            sender.sendMessage("§7[System] 東京の天気を取得中...");
            Bukkit.getScheduler().runTaskAsynchronously(this,
                    () -> fetchAndBroadcastWeather(false));
            return true;
        }

        if (label.equalsIgnoreCase("checksensor")) {
            sender.sendMessage("§7[System] センサーデータを取得中...");
            Bukkit.getScheduler().runTaskAsynchronously(this,
                    () -> fetchAndBroadcastSensor(false));
            return true;
        }

        if (label.equalsIgnoreCase("getdashboard")) {
            if (sender instanceof org.bukkit.entity.Player) {
                org.bukkit.entity.Player player = (org.bukkit.entity.Player) sender;

                // 新しい地図を作成
                org.bukkit.inventory.ItemStack mapItem = new org.bukkit.inventory.ItemStack(org.bukkit.Material.FILLED_MAP);
                org.bukkit.inventory.meta.MapMeta meta = (org.bukkit.inventory.meta.MapMeta) mapItem.getItemMeta();

                MapView view = Bukkit.createMap(player.getWorld());
                // 既存のレンダラーを全削除して、自作レンダラーを追加
                view.getRenderers().clear();
                view.addRenderer(new DashboardRenderer(this));

                meta.setMapView(view);
                meta.setDisplayName("§bIoT Monitor Tablet");
                mapItem.setItemMeta(meta);

                player.getInventory().addItem(mapItem);
                sender.sendMessage("§aダッシュボードを配布しました！");
            }
            return true;
        }

        return false;
    }

    @SuppressWarnings("resource")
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

            String fullMessage = String.format("Tokyo: %s, Temp: %.1f°C", weatherText, temp);

            if (isAuto && weatherText.equals(lastWeatherText)) {
                return;
            }

            lastWeatherText = weatherText;
            boolean finalIsRaining = isRaining;
            boolean finalIsThundering = isThundering;

            Bukkit.getScheduler().runTask(this, () -> {
                org.bukkit.World world = Bukkit.getWorld("world");
                if (world != null) {
                    world.setStorm(finalIsRaining);
                    world.setThundering(finalIsThundering);
                    world.setWeatherDuration(6000 + 100);

                    Component message = Component.text("[WeatherSync] ", TextColor.fromHexString("#55FFFF"))
                            .append(Component.text(fullMessage, NamedTextColor.WHITE));
                    Bukkit.getServer().broadcast(message);

                    if (isAuto) {
                        Component autoMessage = Component.text("[WeatherSync] ", TextColor.fromHexString("#55FFFF"))
                                .append(Component.text("天気が変わりました。", NamedTextColor.GRAY));
                        Bukkit.getServer().broadcast(autoMessage);
                    }
                }
            });
        } catch (Exception e) {
            getLogger().warning("天気取得エラー: " + e.getMessage());
        }
    }

    @SuppressWarnings("resource")
    //@SuppressWarnings("resource")
    private void fetchAndBroadcastSensor(boolean isAuto) {
        try {
            HttpClient client = HttpClient.newHttpClient();
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(NODE_RED_SENSOR_API))
                    .timeout(java.time.Duration.ofSeconds(20))
                    .build();
            HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
            String responseBody = response.body();

            // デバッグ: 生のレスポンスをログに出力（原因特定用）
            // getLogger().info("Node-RED Response: " + responseBody);

            // 修正1: Lenientモードでパースするための設定
            com.google.gson.stream.JsonReader reader = new com.google.gson.stream.JsonReader(new java.io.StringReader(responseBody));
            reader.setLenient(true); // 厳密でないJSONも許容する

            JsonObject json = JsonParser.parseReader(reader).getAsJsonObject();

            int co2 = json.has("co2") ? json.get("co2").getAsInt() : 0;
            double temperature = json.has("temperature") ? json.get("temperature").getAsDouble() : 0.0;
            double humidity = json.has("humidity") ? json.get("humidity").getAsDouble() : 0.0;
            this.currentCO2 = co2;
            this.currentTemp = temperature;
            this.currentHum = humidity;

            if (isAuto && Math.abs(co2 - lastCO2) < 100) {
                return;
            }
            lastCO2 = co2;

            TextColor co2Color;
            String co2Level;
            boolean shouldAlert = false;

            if (co2 < 800) {
                co2Color = NamedTextColor.GREEN;
                co2Level = "良好";
            } else if (co2 < 1000) {
                co2Color = NamedTextColor.YELLOW;
                co2Level = "普通";
            } else if (co2 < 1500) {
                co2Color = NamedTextColor.GOLD;
                co2Level = "注意";
                shouldAlert = true;
            } else {
                co2Color = NamedTextColor.RED;
                co2Level = "危険！換気してください";
                shouldAlert = true;
            }

            boolean finalShouldAlert = shouldAlert;

            Bukkit.getScheduler().runTask(this, () -> {
                Component message = Component.text("[RoomSensor] ", TextColor.fromHexString("#FF55FF"))
                        .append(Component.text("CO2: ", NamedTextColor.WHITE))
                        .append(Component.text(co2 + " ppm ", co2Color))
                        .append(Component.text("(" + co2Level + ") ", co2Color))
                        .append(Component.text("| 温度: " + String.format("%.1f", temperature) + "°C", NamedTextColor.WHITE))
                        .append(Component.text(" | 湿度: " + String.format("%.1f", humidity) + "%", NamedTextColor.WHITE));
                Bukkit.getServer().broadcast(message);

                if (finalShouldAlert) {
                    Component alert = Component.text("[警告] ", NamedTextColor.RED)
                            .append(Component.text("部屋の換気を推奨します！", NamedTextColor.YELLOW));
                    //Bukkit.getServer().broadcast(alert);
                }
            });

        } catch (Exception e) {
            String errorMsg = "センサーデータ取得エラー: " + e.getMessage();
            getLogger().warning(errorMsg);

            // 修正2: エラーをゲーム内にも通知（手動実行時のみ、または常に）
            if (!isAuto) {
                Bukkit.getScheduler().runTask(this, () -> {
                    Bukkit.getServer().broadcast(Component.text("[Error] " + errorMsg, NamedTextColor.RED));
                });
            }
        }
    }

}
