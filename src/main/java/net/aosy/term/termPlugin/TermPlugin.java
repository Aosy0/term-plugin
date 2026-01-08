package net.aosy.term.termPlugin;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import org.bukkit.*;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.MapMeta;
import org.bukkit.map.MapView;
import org.bukkit.plugin.java.JavaPlugin;
import org.jetbrains.annotations.NotNull;

import java.net.URI;
import java.net.http.*;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class TermPlugin extends JavaPlugin implements CommandExecutor {

    private String lastWeatherText = "";
    private int lastCO2 = 0;
    private int currentCO2 = 0;
    private double currentTemp = 0.0;
    private double currentHum = 0.0;
    // ODPT API定数
    private static final String ODPT_API_URL = "https://api.odpt.org/api/v4/odpt:TrainInformation";
    private static final String ODPT_TOKEN = "dtawk6bnrztsxbcrd4ewcm1491lmk7ewwf6irvgnyqndtxafvw39dzxoru5upt7v";
    private String trainStatusText = "Loading...";
    private String lastTrainStatus = "";
    private String hibiyaNextTrain = "Loading...";
    private String tobuNextTrain = "Loading...";
    private String chiyodaUpTrain = "Loading...";     // 千代田線 上り（代々木上原方面）
    private String chiyodaDownTrain = "Loading...";   // 千代田線 下り（綾瀬・取手方面）
    private String jobanUpTrain = "Loading...";       // 常磐線 上り（上野方面）
    private String jobanDownTrain = "Loading...";     // 常磐線 下り（柏・取手方面）
    private static final String ODPT_API_TIMETABLE = "https://api.odpt.org/api/v4/odpt:StationTimetable";

    // Getter
    public String getTrainStatusText() {
        return trainStatusText;
    }

    public int getCurrentCO2() {
        return currentCO2;
    }

    public double getCurrentTemp() {
        return currentTemp;
    }

    public double getCurrentHum() {
        return currentHum;
    }

    // 天気同期のON/OFF（デフォルトfalse推奨）
    private boolean weatherSyncEnabled = false;

    // ダッシュボード用の最新天気情報
    public enum WeatherKind {CLEAR, CLOUDY, RAIN, THUNDER, OTHER}

    private String currentWeatherText = "N/A";
    private WeatherKind currentWeatherKind = WeatherKind.OTHER;

    // DashboardRenderer から参照する getter
    public String getCurrentWeatherText() {
        return currentWeatherText;
    }

    public WeatherKind getCurrentWeatherKind() {
        return currentWeatherKind;
    }

    public String getChiyodaUpTrain() {
        return chiyodaUpTrain;
    }

    public String getChiyodaDownTrain() {
        return chiyodaDownTrain;
    }

    public String getJobanUpTrain() {
        return jobanUpTrain;
    }

    public String getJobanDownTrain() {
        return jobanDownTrain;
    }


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

        getCommand("gettraindashboard").setExecutor(this);

        // 電車情報取得（5分ごと）
        Bukkit.getScheduler().runTaskTimerAsynchronously(this,
                () -> fetchTrainStatus(true), 100L, 6000L);

        Bukkit.getScheduler().runTaskTimerAsynchronously(this,
                () -> fetchHibiyaTimetable(), 100L, 12000L); // 10分ごと

        Bukkit.getScheduler().runTaskTimerAsynchronously(this,
                () -> fetchTobuTimetable(), 100L, 12000L); // 10分ごと

        Bukkit.getScheduler().runTaskTimerAsynchronously(this,
                () -> fetchChiyodaTimetable(), 100L, 12000L);

        // ★常磐線の時刻表取得（10分ごと）
        Bukkit.getScheduler().runTaskTimerAsynchronously(this,
                () -> fetchJobanTimetable(), 200L, 12000L);

        getCommand("getdashboard").setExecutor(this);
        getCommand("gettraindashboard").setExecutor(this);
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
                meta.setDisplayName("§bDashboard");
                mapItem.setItemMeta(meta);

                player.getInventory().addItem(mapItem);
                sender.sendMessage("§aダッシュボードを配布しました！");
            }
            return true;
        }

        if (label.equalsIgnoreCase("weathersync")) {
            if (args.length == 0) {
                sender.sendMessage("§7[System] /weathersync on | off");
                sender.sendMessage("§7[System] Current: " + (weatherSyncEnabled ? "on" : "off"));
                return true;
            }
            String v = args[0].toLowerCase();
            if (v.equals("on")) weatherSyncEnabled = true;
            else if (v.equals("off")) weatherSyncEnabled = false;
            else {
                sender.sendMessage("§c[System] on/off を指定してください");
                return true;
            }
            sender.sendMessage("§a[System] Weather sync: " + (weatherSyncEnabled ? "on" : "off"));
            return true;
        }

        if (label.equalsIgnoreCase("gettraindashboard")) {
            if (sender instanceof Player) {
                Player player = (Player) sender;
                ItemStack mapItem = new ItemStack(Material.FILLED_MAP);
                MapMeta meta = (MapMeta) mapItem.getItemMeta();
                MapView view = Bukkit.createMap(player.getWorld());

                view.getRenderers().clear();
                view.addRenderer(new TrainDashboardRenderer(this)); // 新レンダラー

                meta.setMapView(view);
                meta.setDisplayName("§eTrain Info");
                mapItem.setItemMeta(meta);

                player.getInventory().addItem(mapItem);
                sender.sendMessage("§a電車情報ダッシュボードを配布しました！");
            }
            return true;
        }
        return false;
    }

    @SuppressWarnings("resource")
    private void fetchAndBroadcastWeather(boolean isAuto) {
        try {
            // ※URLはあなたの現行コードに合わせてOK（ここは例）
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

            // 既存の判定ロジックを踏襲（あなたのコードと同じ分岐）[file:35]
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

            // ダッシュボード用に保存（同期OFFでもここは更新される）
            this.currentWeatherText = String.format("%s (%.1fC)", weatherText, temp);
            this.currentWeatherKind =
                    (weatherCode >= 95) ? WeatherKind.THUNDER :
                            (weatherCode >= 51) ? WeatherKind.RAIN :
                                    (weatherCode <= 1) ? WeatherKind.CLEAR :
                                            (weatherCode <= 3) ? WeatherKind.CLOUDY :
                                                    WeatherKind.OTHER;

            // 自動実行で「天気種別」が同じなら、通知を抑制（既存のlastWeatherText運用）[file:35]
            if (isAuto && weatherText.equals(lastWeatherText)) return;
            lastWeatherText = weatherText;

            // 表示メッセージ（同期ON/OFFに関係なく、必要なら出す）
            String fullMessage = String.format("Tokyo: %s, Temp: %.1fC (sync=%s)", weatherText, temp, weatherSyncEnabled);

            boolean finalIsRaining = isRaining;
            boolean finalIsThundering = isThundering;

            Bukkit.getScheduler().runTask(this, () -> {
                if (weatherSyncEnabled) {
                    org.bukkit.World world = Bukkit.getWorld("world");
                    if (world != null) {
                        world.setStorm(finalIsRaining);
                        world.setThundering(finalIsThundering);
                        world.setWeatherDuration(12000); // 安全側に長め
                    }
                }

                // 必要なら表示（好みに応じて isAuto のときだけ/常に など調整）
                Component message = Component.text("[Weather] ", TextColor.fromHexString("#55FFFF"))
                        .append(Component.text(fullMessage, NamedTextColor.WHITE));
                Bukkit.getServer().broadcast(message);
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

            // 通知は「高CO2時」か「100ppm以上変化時」のみ
            //boolean shouldNotify = (co2 > 1500) || (Math.abs(co2 - lastCO2) >= 100);
            boolean shouldNotify = (co2 > 1500);
            if (isAuto && !shouldNotify) {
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

    // 運行情報取得ロジック
    private void fetchTrainStatus(boolean isAuto) {
        try {
            String url = ODPT_API_URL + "?odpt:operator=odpt.Operator:JR-East&acl:consumerKey=" + ODPT_TOKEN;
            HttpClient client = HttpClient.newHttpClient();
            HttpRequest request = HttpRequest.newBuilder().uri(URI.create(url)).build();
            HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());

            JsonArray jsonArray = JsonParser.parseString(response.body()).getAsJsonArray();
            StringBuilder statusBuilder = new StringBuilder();

            for (JsonElement element : jsonArray) {
                JsonObject info = element.getAsJsonObject();
                String railway = info.get("odpt:railway").getAsString();
                String text = info.get("odpt:trainInformationText").getAsString();

                // 路線名の英語化
                String lineName = "Unknown";
                if (railway.contains("Yamanote")) lineName = "Yamanote";
                else if (railway.contains("Chuo")) lineName = "Chuo";
                else continue; // 興味のない路線はスキップ

                // 状況の英語化（簡易判定）
                String status = "Normal";
                if (text.contains("遅延")) status = "DELAY";
                else if (text.contains("見合")) status = "SUSPENDED";
                else if (text.contains("平常")) status = "Normal";
                else status = "Check Info"; // 複雑な日本語の場合

                statusBuilder.append(lineName).append(": ").append(status).append("\n");
            }

            if (statusBuilder.length() == 0) {
                this.trainStatusText = "ALL LINES: NORMAL";
            } else {
                this.trainStatusText = statusBuilder.toString();
            }

        } catch (Exception e) {
            getLogger().warning("ODPT取得エラー: " + e.getMessage());
            this.trainStatusText = "情報取得失敗";
        }
    }

    // 変数を2つ用意して使い分けます
// hibiyaNextTrain -> 中目黒方面（上り）
// tobuNextTrain   -> 東武直通方面（下り）

    private void fetchHibiyaTimetable() {
        try {
            String stationId = "odpt.Station:TokyoMetro.Hibiya.KitaSenju";
            String url = ODPT_API_TIMETABLE + "?"
                    + "odpt:station=" + stationId
                    + "&acl:consumerKey=" + ODPT_TOKEN;

            getLogger().info("[Hibiya] URL: " + url);

            HttpClient client = HttpClient.newHttpClient();
            HttpRequest request = HttpRequest.newBuilder().uri(URI.create(url)).build();
            HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());

            if (response.body().equals("[]")) {
                this.hibiyaNextTrain = "No Data";
                this.tobuNextTrain = "No Data";
                return;
            }

            JsonArray jsonArray = JsonParser.parseString(response.body()).getAsJsonArray();

            String upTrain = null;
            String downTrain = null;

            LocalTime nowTime = LocalTime.now();
            long minDiffUp = Long.MAX_VALUE;
            long minDiffDown = Long.MAX_VALUE;

            for (JsonElement tableElem : jsonArray) {
                JsonObject table = tableElem.getAsJsonObject();
                String direction = table.get("odpt:railDirection").getAsString();

                // ★デバッグ: 方向IDを出力
                getLogger().info("[Hibiya] Direction: " + direction);

                JsonArray objects = table.getAsJsonArray("odpt:stationTimetableObject");
                if (objects != null && objects.size() > 0) {
                    // ★デバッグ: この方向の最初の3件の時刻を出力
                    int count = Math.min(3, objects.size());
                    for (int i = 0; i < count; i++) {
                        JsonObject train = objects.get(i).getAsJsonObject();
                        String timeStr = train.get("odpt:departureTime").getAsString();
                        String dest = "Unknown";
                        if (train.has("odpt:destinationStation")) {
                            String destId = train.get("odpt:destinationStation").getAsJsonArray().get(0).getAsString();
                            dest = destId.substring(destId.lastIndexOf(".") + 1);
                        }
                        getLogger().info("[Hibiya]   Sample " + i + ": " + timeStr + " -> " + dest);
                    }
                }

                boolean isUp = direction.contains("NakaMeguro") || direction.contains("Nakameguro");
                getLogger().info("[Hibiya] Is Up direction? " + isUp);

                if (objects == null) continue;

                for (JsonElement obj : objects) {
                    JsonObject train = obj.getAsJsonObject();
                    String timeStr = train.get("odpt:departureTime").getAsString();

                    int hour = Integer.parseInt(timeStr.split(":")[0]);
                    if (hour >= 24) continue;

                    LocalTime depTime = LocalTime.parse(timeStr, DateTimeFormatter.ofPattern("HH:mm"));

                    if (depTime.isAfter(nowTime)) {
                        long diff = java.time.Duration.between(nowTime, depTime).toMinutes();

                        String dest = "Unknown";
                        if (train.has("odpt:destinationStation")) {
                            String destId = train.get("odpt:destinationStation").getAsJsonArray().get(0).getAsString();
                            dest = destId.substring(destId.lastIndexOf(".") + 1);
                        }

                        String formatStr = String.format("%s (%s)", timeStr, dest);

                        if (isUp) {
                            if (diff < minDiffUp) {
                                minDiffUp = diff;
                                upTrain = formatStr;
                            }
                        } else {
                            if (diff < minDiffDown) {
                                minDiffDown = diff;
                                downTrain = formatStr;
                            }
                        }
                    }
                }
            }

            this.hibiyaNextTrain = (upTrain != null) ? upTrain : "Ended";
            this.tobuNextTrain   = (downTrain != null) ? downTrain : "Ended";

            getLogger().info("[Hibiya] Final Up: " + this.hibiyaNextTrain);
            getLogger().info("[Tobu]   Final Down: " + this.tobuNextTrain);

        } catch (Exception e) {
            getLogger().warning("Hibiya Error: " + e.getMessage());
            e.printStackTrace();
        }
    }




    public String getHibiyaNextTrain() {
        return hibiyaNextTrain;
    }

    private void fetchTobuTimetable() {
        try {
            // 1. まずは「日比谷線ホーム（各駅停車メイン）」の北千住駅をチェック
            // 北千住の各駅停車はここから発車し、東武線へ直通します
            String metroStationId = "odpt.Station:TokyoMetro.Hibiya.KitaSenju";
            String metroUrl = ODPT_API_TIMETABLE + "?"
                    + "odpt:station=" + metroStationId
                    + "&acl:consumerKey=" + ODPT_TOKEN;

            // 2. 「東武線ホーム（急行・特急メイン）」も念のため定義
            String tobuStationId = "odpt.Station:Tobu.Isesaki.KitaSenju";
            String tobuUrl = ODPT_API_TIMETABLE + "?"
                    + "odpt:station=" + tobuStationId
                    + "&acl:consumerKey=" + ODPT_TOKEN;

            HttpClient client = HttpClient.newHttpClient();
            String nextDeparture = null;
            LocalTime nowTime = LocalTime.now();
            long minDiff = Long.MAX_VALUE;

            // ★まず日比谷線（各駅停車）を取得
            getLogger().info("[Train] Checking Hibiya Line (Local)...");
            nextDeparture = findNextTrain(client, metroUrl, nowTime);

            // ★もし日比谷線で見つからなければ（または急行も混ぜたいなら）、東武線ホームも取得
            // 今回は「各駅停車」希望とのことなので、日比谷線優先でOK
            if (nextDeparture == null) {
                getLogger().info("[Train] Checking Tobu Ground Platforms...");
                nextDeparture = findNextTrain(client, tobuUrl, nowTime);
            }

            if (nextDeparture != null) {
                this.tobuNextTrain = "Next: " + nextDeparture;
                getLogger().info("[Train] Updated: " + nextDeparture);
            } else {
                this.tobuNextTrain = "Service Ended";
                getLogger().info("[Train] No trains found.");
            }

        } catch (Exception e) {
            getLogger().warning("Train Error: " + e.getMessage());
            e.printStackTrace();
            this.tobuNextTrain = "Error";
        }
    }

    private void fetchChiyodaTimetable() {
        try {
            String stationId = "odpt.Station:TokyoMetro.Chiyoda.KitaSenju";
            String url = ODPT_API_TIMETABLE + "?"
                    + "odpt:station=" + stationId
                    + "&acl:consumerKey=" + ODPT_TOKEN;

            HttpClient client = HttpClient.newHttpClient();
            HttpRequest request = HttpRequest.newBuilder().uri(URI.create(url)).build();
            HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());

            if (response.body().equals("[]")) {
                this.chiyodaUpTrain = "No Data";
                this.chiyodaDownTrain = "No Data";
                return;
            }

            JsonArray jsonArray = JsonParser.parseString(response.body()).getAsJsonArray();

            String upTrain = null;
            String downTrain = null;
            LocalTime nowTime = LocalTime.now();
            long minDiffUp = Long.MAX_VALUE;
            long minDiffDown = Long.MAX_VALUE;

            for (JsonElement tableElem : jsonArray) {
                JsonObject table = tableElem.getAsJsonObject();
                String direction = table.get("odpt:railDirection").getAsString();

                // 方向判定
                // YoyogiUehara（代々木上原）方面が上り
                // Ayase（綾瀬）、Abiko（我孫子）方面が下り
                boolean isUp = direction.contains("YoyogiUehara") || direction.contains("Yoyogiuehara");

                JsonArray objects = table.getAsJsonArray("odpt:stationTimetableObject");
                if (objects == null) continue;

                for (JsonElement obj : objects) {
                    JsonObject train = obj.getAsJsonObject();
                    String timeStr = train.get("odpt:departureTime").getAsString();

                    int hour = Integer.parseInt(timeStr.split(":")[0]);
                    if (hour >= 24) continue;

                    LocalTime depTime = LocalTime.parse(timeStr, DateTimeFormatter.ofPattern("HH:mm"));

                    if (depTime.isAfter(nowTime)) {
                        long diff = java.time.Duration.between(nowTime, depTime).toMinutes();

                        String dest = "Unknown";
                        if (train.has("odpt:destinationStation")) {
                            String destId = train.get("odpt:destinationStation").getAsJsonArray().get(0).getAsString();
                            dest = destId.substring(destId.lastIndexOf(".") + 1);
                        }

                        String formatStr = String.format("%s (%s)", timeStr, dest);

                        if (isUp) {
                            if (diff < minDiffUp) {
                                minDiffUp = diff;
                                upTrain = formatStr;
                            }
                        } else {
                            if (diff < minDiffDown) {
                                minDiffDown = diff;
                                downTrain = formatStr;
                            }
                        }
                    }
                }
            }

            this.chiyodaUpTrain = (upTrain != null) ? upTrain : "Ended";
            this.chiyodaDownTrain = (downTrain != null) ? downTrain : "Ended";

            getLogger().info("[Chiyoda] Up: " + this.chiyodaUpTrain);
            getLogger().info("[Chiyoda] Down: " + this.chiyodaDownTrain);

        } catch (Exception e) {
            getLogger().warning("Chiyoda Error: " + e.getMessage());
            e.printStackTrace();
        }
    }

    private void fetchJobanTimetable() {
        try {
            // 常磐線各駅停車（千代田線直通）
            String stationId = "odpt.Station:JR-East.JobanLocal.KitaSenju";
            String url = ODPT_API_TIMETABLE + "?"
                    + "odpt:station=" + stationId
                    + "&acl:consumerKey=" + ODPT_TOKEN;

            HttpClient client = HttpClient.newHttpClient();
            HttpRequest request = HttpRequest.newBuilder().uri(URI.create(url)).build();
            HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());

            if (response.body().equals("[]")) {
                this.jobanUpTrain = "No Data";
                this.jobanDownTrain = "No Data";
                return;
            }

            JsonArray jsonArray = JsonParser.parseString(response.body()).getAsJsonArray();

            String upTrain = null;
            String downTrain = null;
            LocalTime nowTime = LocalTime.now();
            long minDiffUp = Long.MAX_VALUE;
            long minDiffDown = Long.MAX_VALUE;

            for (JsonElement tableElem : jsonArray) {
                JsonObject table = tableElem.getAsJsonObject();
                String direction = table.get("odpt:railDirection").getAsString();

                // 方向判定
                // Ueno（上野）、Tokyo（東京）方面が上り
                // Toride（取手）、Abiko（我孫子）方面が下り
                boolean isUp = direction.contains("Ueno") || direction.contains("Tokyo");

                JsonArray objects = table.getAsJsonArray("odpt:stationTimetableObject");
                if (objects == null) continue;

                for (JsonElement obj : objects) {
                    JsonObject train = obj.getAsJsonObject();
                    String timeStr = train.get("odpt:departureTime").getAsString();

                    int hour = Integer.parseInt(timeStr.split(":")[0]);
                    if (hour >= 24) continue;

                    LocalTime depTime = LocalTime.parse(timeStr, DateTimeFormatter.ofPattern("HH:mm"));

                    if (depTime.isAfter(nowTime)) {
                        long diff = java.time.Duration.between(nowTime, depTime).toMinutes();

                        String dest = "Unknown";
                        if (train.has("odpt:destinationStation")) {
                            String destId = train.get("odpt:destinationStation").getAsJsonArray().get(0).getAsString();
                            dest = destId.substring(destId.lastIndexOf(".") + 1);
                        }

                        String formatStr = String.format("%s (%s)", timeStr, dest);

                        if (isUp) {
                            if (diff < minDiffUp) {
                                minDiffUp = diff;
                                upTrain = formatStr;
                            }
                        } else {
                            if (diff < minDiffDown) {
                                minDiffDown = diff;
                                downTrain = formatStr;
                            }
                        }
                    }
                }
            }

            this.jobanUpTrain = (upTrain != null) ? upTrain : "Ended";
            this.jobanDownTrain = (downTrain != null) ? downTrain : "Ended";

            getLogger().info("[Joban] Up: " + this.jobanUpTrain);
            getLogger().info("[Joban] Down: " + this.jobanDownTrain);

        } catch (Exception e) {
            getLogger().warning("Joban Error: " + e.getMessage());
            e.printStackTrace();
        }
    }


    // 共通ロジックをメソッド化
    private String findNextTrain(HttpClient client, String url, LocalTime nowTime) throws Exception {
        HttpRequest request = HttpRequest.newBuilder().uri(URI.create(url)).build();
        HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());

        if (response.body().equals("[]")) return null;

        JsonArray jsonArray = JsonParser.parseString(response.body()).getAsJsonArray();
        String foundTrain = null;
        long currentMinDiff = Long.MAX_VALUE;

        for (JsonElement tableElem : jsonArray) {
            JsonObject table = tableElem.getAsJsonObject();

            // 方向チェック:
            // 東京メトロの場合: odpt.RailDirection:TokyoMetro.Hibiya.KitaSenju (A線/B線)
            // 東武動物公園方面は「B線 (KitaSenju/MinamiKurihashi)」など
            String direction = table.get("odpt:railDirection").getAsString();

            // 「中目黒(Naka-meguro)」や「浅草(Asakusa)」行きは除外（上り）
            if (direction.contains("Nakameguro") || direction.contains("Asakusa") || direction.contains("Roppongi")) {
                continue;
            }

            JsonArray objects = table.getAsJsonArray("odpt:stationTimetableObject");
            if (objects == null) continue;

            for (JsonElement obj : objects) {
                JsonObject train = obj.getAsJsonObject();
                String timeStr = train.get("odpt:departureTime").getAsString();
                int hour = Integer.parseInt(timeStr.split(":")[0]);
                if (hour >= 24) continue;

                LocalTime depTime = LocalTime.parse(timeStr, DateTimeFormatter.ofPattern("HH:mm"));

                if (depTime.isAfter(nowTime)) {
                    long diff = java.time.Duration.between(nowTime, depTime).toMinutes();

                    if (diff < currentMinDiff) {
                        currentMinDiff = diff;

                        String dest = "Unknown";
                        if (train.has("odpt:destinationStation")) {
                            String destId = train.get("odpt:destinationStation").getAsJsonArray().get(0).getAsString();
                            dest = destId.substring(destId.lastIndexOf(".") + 1);
                        }

                        String trainType = "";
                        if (train.has("odpt:trainType")) {
                            String typeId = train.get("odpt:trainType").getAsString();
                            // Local, Expressなどを簡易抽出
                            trainType = typeId.substring(typeId.lastIndexOf(".") + 1).replace("TokyoMetro.", "");
                        }

                        foundTrain = String.format("%s%s (%s)", trainType.equals("Local") ? "" : trainType+" ", timeStr, dest);
                    }
                }
            }
        }
        return foundTrain;
    }

    public String getTobuNextTrain() {
        return this.tobuNextTrain;
    }


}
