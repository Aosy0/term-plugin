package net.aosy.term.termPlugin;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.net.URI;
import java.net.http.*;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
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

public final class TermPlugin extends JavaPlugin implements CommandExecutor {

  private String lastWeatherText = "";
  private int lastCO2 = 0;
  private int currentCO2 = 0;
  private double currentTemp = 0.0;
  private double currentHum = 0.0;
  // ODPT API定数
  private static final String ODPT_API_URL =
      "https://api.odpt.org/api/v4/odpt:TrainInformation";
  private static final String ODPT_TOKEN =
      "dtawk6bnrztsxbcrd4ewcm1491lmk7ewwf6irvgnyqndtxafvw39dzxoru5upt7v";

  // 更新間隔定数（ticks: 20 ticks = 1秒）
  private static final long WEATHER_UPDATE_INTERVAL = 6000L;        // 5分
  private static final long SENSOR_UPDATE_INTERVAL = 600L;          // 30秒
  private static final long TRAIN_STATUS_UPDATE_INTERVAL = 6000L;   // 5分
  private static final long TRAIN_TIMETABLE_UPDATE_INTERVAL = 300L; // 15秒

  private String trainStatusText = "Loading...";
  private String lastTrainStatus = "";
  private String hibiyaNextTrain = "Loading..."; // 日比谷線 下り（中目黒方面）
  private String chiyodaDownTrain =
      "Loading..."; // 千代田線 下り（代々木上原方面）
  private String chiyodaUpTrain =
      "Loading..."; // 千代田線 上り（綾瀬・我孫子方面）

  // 遅延状態フラグ
  private boolean hibiyaDelayed = false;
  private boolean chiyodaDelayed = false;

  private static final String ODPT_API_TIMETABLE =
      "https://api.odpt.org/api/v4/odpt:StationTimetable";

  // Getter
  public String getTrainStatusText() { return trainStatusText; }

  public int getCurrentCO2() { return currentCO2; }

  public double getCurrentTemp() { return currentTemp; }

  public double getCurrentHum() { return currentHum; }

  // 日比谷線は中目黒方面（下り）のみ
  public String getHibiyaNextTrain() { return hibiyaNextTrain; }

  // 千代田線の下り（代々木上原方面）
  public String getChiyodaDownTrain() { return chiyodaDownTrain; }

  // 千代田線の上り（綾瀬・我孫子方面）
  public String getChiyodaUpTrain() { return chiyodaUpTrain; }

  // 遅延状態のgetter
  public boolean isHibiyaDelayed() { return hibiyaDelayed; }
  public boolean isChiyodaDelayed() { return chiyodaDelayed; }

  // ダッシュボード用の最新天気情報
  private String currentWeatherText = "N/A";
  private double outdoorTemp = 0.0;
  private double outdoorHum = 0.0;
  private double apparentTemp = 0.0;

  // DashboardRenderer から参照する getter
  public String getCurrentWeatherText() { return currentWeatherText; }
  public double getOutdoorTemp() { return outdoorTemp; }
  public double getOutdoorHum() { return outdoorHum; }
  public double getApparentTemp() { return apparentTemp; }

  // Node-REDのIPと、新しく作成したパスを指定
  private static final String NODE_RED_SENSOR_API =
      "https://nodered.aosy-minipc.theworkpc.com/minecraft/sensor";
  // または Cloudflare Tunnel使用の場合
  // private static final String NODE_RED_SENSOR_API =
  // "https://mqtt.aosy.f5.si/minecraft/sensor";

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
    Bukkit.getScheduler().runTaskTimerAsynchronously(
        this,
        () -> fetchAndBroadcastWeather(true), 0L, WEATHER_UPDATE_INTERVAL);

    // センサーデータ取得（30秒ごと）
    Bukkit.getScheduler().runTaskTimerAsynchronously(
        this,
        () -> fetchAndBroadcastSensor(true), 100L, SENSOR_UPDATE_INTERVAL);

    // 電車運行情報取得（5分ごと）
    Bukkit.getScheduler().runTaskTimerAsynchronously(
        this, () -> fetchTrainStatus(true), 100L, TRAIN_STATUS_UPDATE_INTERVAL);

    // ★日比谷線の時刻表取得（15秒ごと）
    Bukkit.getScheduler().runTaskTimerAsynchronously(
        this,
        () -> fetchHibiyaTimetable(), 100L, TRAIN_TIMETABLE_UPDATE_INTERVAL);

    // ★千代田線の時刻表取得（15秒ごと）
    Bukkit.getScheduler().runTaskTimerAsynchronously(
        this,
        () -> fetchChiyodaTimetable(), 200L, TRAIN_TIMETABLE_UPDATE_INTERVAL);

    // ★東京メトロ運行情報取得（15秒ごと）
    Bukkit.getScheduler().runTaskTimerAsynchronously(
        this,
        () -> fetchMetroTrainInfo(), 50L, TRAIN_TIMETABLE_UPDATE_INTERVAL);

    getCommand("getdashboard").setExecutor(this);
    getCommand("gettraindashboard").setExecutor(this);
  }

  @Override
  public boolean onCommand(@NotNull CommandSender sender,
                           @NotNull Command command, @NotNull String label,
                           @NotNull String[] args) {
    if (label.equalsIgnoreCase("checkweather")) {
      sender.sendMessage("§7[System] 東京の天気を取得中...");
      Bukkit.getScheduler().runTaskAsynchronously(
          this, () -> fetchAndBroadcastWeather(false));
      return true;
    }

    if (label.equalsIgnoreCase("checksensor")) {
      sender.sendMessage("§7[System] センサーデータを取得中...");
      Bukkit.getScheduler().runTaskAsynchronously(
          this, () -> fetchAndBroadcastSensor(false));
      return true;
    }

    if (label.equalsIgnoreCase("getdashboard")) {
      if (sender instanceof org.bukkit.entity.Player) {
        org.bukkit.entity.Player player = (org.bukkit.entity.Player)sender;

        // 新しい地図を作成
        org.bukkit.inventory.ItemStack mapItem =
            new org.bukkit.inventory.ItemStack(org.bukkit.Material.FILLED_MAP);
        org.bukkit.inventory.meta.MapMeta meta =
            (org.bukkit.inventory.meta.MapMeta)mapItem.getItemMeta();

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

    if (label.equalsIgnoreCase("gettraindashboard")) {
      if (sender instanceof Player) {
        Player player = (Player)sender;
        ItemStack mapItem = new ItemStack(Material.FILLED_MAP);
        MapMeta meta = (MapMeta)mapItem.getItemMeta();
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
      String url = "https://api.open-meteo.com/v1/"
                   + "forecast?latitude=35.6895&longitude=139.6917"
                   + "&current=temperature_2m,relative_humidity_2m,apparent_"
                   + "temperature,weather_code"
                   + "&timezone=Asia%2FTokyo";

      HttpClient client = HttpClient.newHttpClient();
      HttpRequest request =
          HttpRequest.newBuilder().uri(URI.create(url)).build();
      HttpResponse<String> response =
          client.send(request, HttpResponse.BodyHandlers.ofString());

      JsonObject json =
          JsonParser.parseString(response.body()).getAsJsonObject();
      JsonObject current = json.getAsJsonObject("current");

      double temp = current.get("temperature_2m").getAsDouble();
      double hum = current.get("relative_humidity_2m").getAsDouble();
      double apparent = current.get("apparent_temperature").getAsDouble();
      int weatherCode = current.get("weather_code").getAsInt();

      // WMO Weather Code に基づく天気テキスト判定
      String weatherText;
      if (weatherCode == 0)
        weatherText = "Clear";
      else if (weatherCode == 1)
        weatherText = "Mainly Clear";
      else if (weatherCode == 2)
        weatherText = "Partly Cloudy";
      else if (weatherCode == 3)
        weatherText = "Cloudy";
      else if (weatherCode == 45 || weatherCode == 48)
        weatherText = "Fog";
      else if (weatherCode >= 51 && weatherCode <= 57)
        weatherText = "Drizzle";
      else if (weatherCode >= 61 && weatherCode <= 67)
        weatherText = "Rain";
      else if (weatherCode >= 71 && weatherCode <= 77)
        weatherText = "Snow";
      else if (weatherCode >= 80 && weatherCode <= 82)
        weatherText = "Showers";
      else if (weatherCode >= 85 && weatherCode <= 86)
        weatherText = "Snow Showers";
      else if (weatherCode >= 95)
        weatherText = "Thunderstorm";
      else
        weatherText = "Unknown (" + weatherCode + ")";

      // ダッシュボード用に保存
      this.currentWeatherText = weatherText;
      this.outdoorTemp = temp;
      this.outdoorHum = hum;
      this.apparentTemp = apparent;

      // 自動実行で状態が変わっていなければ通知を抑制
      if (isAuto && weatherText.equals(lastWeatherText))
        return;
      lastWeatherText = weatherText;

      getLogger().info(String.format(
          "[Weather] Tokyo: %s, Temp: %.1fC, Hum: %.0f%%, Feels: %.1fC",
          weatherText, temp, hum, apparent));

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
      HttpResponse<String> response =
          client.send(request, HttpResponse.BodyHandlers.ofString());
      String responseBody = response.body();

      // デバッグ: 生のレスポンスをログに出力（原因特定用）
      // getLogger().info("Node-RED Response: " + responseBody);

      // 修正1: Lenientモードでパースするための設定
      com.google.gson.stream.JsonReader reader =
          new com.google.gson.stream.JsonReader(
              new java.io.StringReader(responseBody));
      reader.setLenient(true); // 厳密でないJSONも許容する

      JsonObject json = JsonParser.parseReader(reader).getAsJsonObject();

      int co2 = json.has("co2") ? json.get("co2").getAsInt() : 0;
      double temperature =
          json.has("temperature") ? json.get("temperature").getAsDouble() : 0.0;
      double humidity =
          json.has("humidity") ? json.get("humidity").getAsDouble() : 0.0;
      this.currentCO2 = co2;
      this.currentTemp = temperature;
      this.currentHum = humidity;

      // 通知は「高CO2時」か「100ppm以上変化時」のみ
      // boolean shouldNotify = (co2 > 1500) || (Math.abs(co2 - lastCO2) >=
      // 100);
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
        Component message =
            Component.text("[RoomSensor] ", TextColor.fromHexString("#FF55FF"))
                .append(Component.text("CO2: ", NamedTextColor.WHITE))
                .append(Component.text(co2 + " ppm ", co2Color))
                .append(Component.text("(" + co2Level + ") ", co2Color))
                .append(Component.text(
                    "| 温度: " + String.format("%.1f", temperature) + "°C",
                    NamedTextColor.WHITE))
                .append(Component.text(
                    " | 湿度: " + String.format("%.1f", humidity) + "%",
                    NamedTextColor.WHITE));
        Bukkit.getServer().broadcast(message);

        if (finalShouldAlert) {
          Component alert =
              Component.text("[警告] ", NamedTextColor.RED)
                  .append(Component.text("部屋の換気を推奨します！",
                                         NamedTextColor.YELLOW));
          // Bukkit.getServer().broadcast(alert);
        }
      });

    } catch (Exception e) {
      String errorMsg = "センサーデータ取得エラー: " + e.getMessage();
      getLogger().warning(errorMsg);

      // 修正2: エラーをゲーム内にも通知（手動実行時のみ、または常に）
      if (!isAuto) {
        Bukkit.getScheduler().runTask(this, () -> {
          Bukkit.getServer().broadcast(
              Component.text("[Error] " + errorMsg, NamedTextColor.RED));
        });
      }
    }
  }

  // 運行情報取得ロジック
  private void fetchTrainStatus(boolean isAuto) {
    try {
      String url = ODPT_API_URL +
                   "?odpt:operator=odpt.Operator:JR-East&acl:consumerKey=" +
                   ODPT_TOKEN;
      HttpClient client = HttpClient.newHttpClient();
      HttpRequest request =
          HttpRequest.newBuilder().uri(URI.create(url)).build();
      HttpResponse<String> response =
          client.send(request, HttpResponse.BodyHandlers.ofString());

      JsonArray jsonArray =
          JsonParser.parseString(response.body()).getAsJsonArray();
      StringBuilder statusBuilder = new StringBuilder();

      for (JsonElement element : jsonArray) {
        JsonObject info = element.getAsJsonObject();
        String railway = info.get("odpt:railway").getAsString();
        String text = info.get("odpt:trainInformationText").getAsString();

        // 路線名の英語化
        String lineName = "Unknown";
        if (railway.contains("Yamanote"))
          lineName = "Yamanote";
        else if (railway.contains("Chuo"))
          lineName = "Chuo";
        else
          continue; // 興味のない路線はスキップ

        // 状況の英語化（簡易判定）
        String status = "Normal";
        if (text.contains("遅延"))
          status = "DELAY";
        else if (text.contains("見合"))
          status = "SUSPENDED";
        else if (text.contains("平常"))
          status = "Normal";
        else
          status = "Check Info"; // 複雑な日本語の場合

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
                   + "odpt:station=" + stationId +
                   "&acl:consumerKey=" + ODPT_TOKEN;

      HttpClient client = HttpClient.newHttpClient();
      HttpRequest request =
          HttpRequest.newBuilder().uri(URI.create(url)).build();
      HttpResponse<String> response =
          client.send(request, HttpResponse.BodyHandlers.ofString());

      if (response.body().equals("[]")) {
        this.hibiyaNextTrain = "No Data";
        return;
      }

      JsonArray jsonArray =
          JsonParser.parseString(response.body()).getAsJsonArray();
      String nextTrain = null;
      LocalTime nowTime = LocalTime.now();
      long minDiff = Long.MAX_VALUE;

      for (JsonElement tableElem : jsonArray) {
        JsonObject table = tableElem.getAsJsonObject();

        // 曜日判定：土日なら SaturdayHoliday、それ以外は Weekday
        java.time.DayOfWeek dayOfWeek =
            java.time.LocalDate.now().getDayOfWeek();
        boolean isWeekend = (dayOfWeek == java.time.DayOfWeek.SATURDAY ||
                             dayOfWeek == java.time.DayOfWeek.SUNDAY);
        String targetCalendar = isWeekend ? "SaturdayHoliday" : "Weekday";

        // カレンダー（曜日）チェック：対象外の曜日はスキップ
        String calendar = table.has("odpt:calendar")
                              ? table.get("odpt:calendar").getAsString()
                              : "";
        if (!calendar.contains(targetCalendar)) {
          continue;
        }

        String direction = table.get("odpt:railDirection").getAsString();

        if (!direction.contains("NakaMeguro"))
          continue;

        JsonArray objects = table.getAsJsonArray("odpt:stationTimetableObject");
        if (objects == null)
          continue;

        for (JsonElement obj : objects) {
          JsonObject train = obj.getAsJsonObject();
          String timeStr = train.get("odpt:departureTime").getAsString();

          int hour = Integer.parseInt(timeStr.split(":")[0]);
          if (hour >= 24)
            continue;

          LocalTime depTime =
              LocalTime.parse(timeStr, DateTimeFormatter.ofPattern("HH:mm"));

          if (depTime.isAfter(nowTime)) {
            long diff =
                java.time.Duration.between(nowTime, depTime).toMinutes();
            if (diff < minDiff) {
              minDiff = diff;

              // 行き先を取得（省略あり）
              String dest = "Unknown";
              if (train.has("odpt:destinationStation")) {
                JsonArray destArray =
                    train.getAsJsonArray("odpt:destinationStation");
                if (destArray.size() > 0) {
                  String destId = destArray.get(0).getAsString();
                  dest = destId.substring(destId.lastIndexOf(".") + 1);
                  dest = shortenStationName(dest); // 短縮形に変換
                }
              }

              // カッコ形式で表示
              nextTrain = timeStr + " (" + dest + ")";
            }
          }
        }
      }

      this.hibiyaNextTrain = (nextTrain != null) ? nextTrain : "Ended";
      // getLogger().info("[Hibiya] Next: " + this.hibiyaNextTrain);

    } catch (Exception e) {
      getLogger().warning("Hibiya Error: " + e.getMessage());
      e.printStackTrace();
      this.hibiyaNextTrain = "Error";
    }
  }

  private void fetchChiyodaTimetable() {
    try {
      String stationId = "odpt.Station:TokyoMetro.Chiyoda.KitaSenju";
      String url = ODPT_API_TIMETABLE + "?"
                   + "odpt:station=" + stationId +
                   "&acl:consumerKey=" + ODPT_TOKEN;

      HttpClient client = HttpClient.newHttpClient();
      HttpRequest request =
          HttpRequest.newBuilder().uri(URI.create(url)).build();
      HttpResponse<String> response =
          client.send(request, HttpResponse.BodyHandlers.ofString());

      if (response.body().equals("[]")) {
        this.chiyodaDownTrain = "No Data";
        this.chiyodaUpTrain = "No Data";
        return;
      }

      JsonArray jsonArray =
          JsonParser.parseString(response.body()).getAsJsonArray();
      String downTrain = null;
      String upTrain = null;
      LocalTime nowTime = LocalTime.now();
      long minDiffDown = Long.MAX_VALUE;
      long minDiffUp = Long.MAX_VALUE;

      // 曜日判定：土日なら SaturdayHoliday、それ以外は Weekday
      java.time.DayOfWeek dayOfWeek = java.time.LocalDate.now().getDayOfWeek();
      boolean isWeekend = (dayOfWeek == java.time.DayOfWeek.SATURDAY ||
                           dayOfWeek == java.time.DayOfWeek.SUNDAY);
      String targetCalendar = isWeekend ? "SaturdayHoliday" : "Weekday";

      for (JsonElement tableElem : jsonArray) {
        JsonObject table = tableElem.getAsJsonObject();

        // カレンダー（曜日）チェック：対象外の曜日はスキップ
        String calendar = table.has("odpt:calendar")
                              ? table.get("odpt:calendar").getAsString()
                              : "";
        if (!calendar.contains(targetCalendar)) {
          continue;
        }

        String direction = table.get("odpt:railDirection").getAsString();

        // 方向判定：YoyogiUeharaなら下り、KitaAyaseなら上り
        boolean isDown = direction.contains("YoyogiUehara");
        boolean isUp = direction.contains("KitaAyase");

        // どちらでもなければスキップ（念のため）
        if (!isDown && !isUp)
          continue;

        JsonArray objects = table.getAsJsonArray("odpt:stationTimetableObject");
        if (objects == null)
          continue;

        for (JsonElement obj : objects) {
          JsonObject train = obj.getAsJsonObject();
          String timeStr = train.get("odpt:departureTime").getAsString();

          int hour = Integer.parseInt(timeStr.split(":")[0]);
          if (hour >= 24)
            continue;

          LocalTime depTime =
              LocalTime.parse(timeStr, DateTimeFormatter.ofPattern("HH:mm"));

          if (depTime.isAfter(nowTime)) {
            long diff =
                java.time.Duration.between(nowTime, depTime).toMinutes();

            // 行き先を取得（省略あり）
            String dest = "Unknown";
            if (train.has("odpt:destinationStation")) {
              JsonArray destArray =
                  train.getAsJsonArray("odpt:destinationStation");
              if (destArray.size() > 0) {
                String destId = destArray.get(0).getAsString();
                dest = destId.substring(destId.lastIndexOf(".") + 1);
                dest = shortenStationName(dest); // 短縮形に変換
              }
            }

            // カッコ形式で表示
            String formatStr = timeStr + " (" + dest + ")";

            if (isDown) {
              if (diff < minDiffDown) {
                minDiffDown = diff;
                downTrain = formatStr;
              }
            } else if (isUp) {
              if (diff < minDiffUp) {
                minDiffUp = diff;
                upTrain = formatStr;
              }
            }
          }
        }
      }

      this.chiyodaDownTrain = (downTrain != null) ? downTrain : "Ended";
      this.chiyodaUpTrain = (upTrain != null) ? upTrain : "Ended";

      // getLogger().info("[Chiyoda] Down: " + this.chiyodaDownTrain);
      // getLogger().info("[Chiyoda] Up: " + this.chiyodaUpTrain);

    } catch (Exception e) {
      getLogger().warning("Chiyoda Error: " + e.getMessage());
      e.printStackTrace();
      this.chiyodaDownTrain = "Error";
      this.chiyodaUpTrain = "Error";
    }
  }

  /**
   * 東京メトロの運行情報を取得し、遅延状態を更新
   */
  private void fetchMetroTrainInfo() {
    try {
      String url =
          ODPT_API_URL +
          "?odpt:operator=odpt.Operator:TokyoMetro&acl:consumerKey=" +
          ODPT_TOKEN;
      HttpClient client = HttpClient.newHttpClient();
      HttpRequest request =
          HttpRequest.newBuilder().uri(URI.create(url)).build();
      HttpResponse<String> response =
          client.send(request, HttpResponse.BodyHandlers.ofString());

      JsonArray jsonArray =
          JsonParser.parseString(response.body()).getAsJsonArray();

      boolean hibiyaDelay = false;
      boolean chiyodaDelay = false;

      for (JsonElement element : jsonArray) {
        JsonObject info = element.getAsJsonObject();
        String railway = info.has("odpt:railway")
                             ? info.get("odpt:railway").getAsString()
                             : "";
        JsonObject textObj =
            info.has("odpt:trainInformationText")
                ? info.getAsJsonObject("odpt:trainInformationText")
                : null;
        String text = (textObj != null && textObj.has("ja"))
                          ? textObj.get("ja").getAsString()
                          : "";

        // 遅延判定：「平常」以外のキーワードを検出
        boolean isDelayed = !text.contains("平常") &&
                            (text.contains("遅延") || text.contains("遅れ") ||
                             text.contains("見合") || text.contains("運休") ||
                             text.contains("運転見合わせ"));

        if (railway.contains("Hibiya")) {
          hibiyaDelay = isDelayed;
          if (isDelayed) {
            getLogger().info("[TrainInfo] Hibiya Line: DELAYED - " + text);
          }
        } else if (railway.contains("Chiyoda")) {
          chiyodaDelay = isDelayed;
          if (isDelayed) {
            getLogger().info("[TrainInfo] Chiyoda Line: DELAYED - " + text);
          }
        }
      }

      this.hibiyaDelayed = hibiyaDelay;
      this.chiyodaDelayed = chiyodaDelay;

    } catch (Exception e) {
      getLogger().warning("Metro TrainInfo Error: " + e.getMessage());
    }
  }

  /**
   * 駅名を短縮形に変換（表示用）
   */
  private String shortenStationName(String stationName) {
    // 長い駅名を短縮
    switch (stationName) {
    case "YoyogiUehara":
      return "Yoyogi-U";
    case "Yoyogiuehara":
      return "Yoyogi-U";
    case "NakaMeguro":
      return "Naka-M";
    case "Nakameguro":
      return "Naka-M";
    case "KitaAyase":
      return "Kita-A";
    case "MinamiSenju":
      return "Minami-S";
    case "SeijogakuenMae":
      return "Seijo";
    case "MukogaokaYuen":
      return "Mukogaoka";
    case "MinamiKurihashi":
      return "M-Kuri";
    case "TobuDoubutsuKoen":
      return "Tobu-Zoo";
    case "MeijiJingumae":
      return "Meiji-J";
    case "KitaSenju":
      return "K.Senju";
    default:
      // 10文字以上なら先頭8文字+..
      if (stationName.length() > 10) {
        return stationName.substring(0, 8) + "..";
      }
      return stationName;
    }
  }

  // 共通ロジックをメソッド化
  private String findNextTrain(HttpClient client, String url, LocalTime nowTime)
      throws Exception {
    HttpRequest request = HttpRequest.newBuilder().uri(URI.create(url)).build();
    HttpResponse<String> response =
        client.send(request, HttpResponse.BodyHandlers.ofString());

    if (response.body().equals("[]"))
      return null;

    JsonArray jsonArray =
        JsonParser.parseString(response.body()).getAsJsonArray();
    String foundTrain = null;
    long currentMinDiff = Long.MAX_VALUE;

    for (JsonElement tableElem : jsonArray) {
      JsonObject table = tableElem.getAsJsonObject();

      // 方向チェック:
      // 東京メトロの場合: odpt.RailDirection:TokyoMetro.Hibiya.KitaSenju
      // (A線/B線) 東武動物公園方面は「B線 (KitaSenju/MinamiKurihashi)」など
      String direction = table.get("odpt:railDirection").getAsString();

      // 「中目黒(Naka-meguro)」や「浅草(Asakusa)」行きは除外（上り）
      if (direction.contains("Nakameguro") || direction.contains("Asakusa") ||
          direction.contains("Roppongi")) {
        continue;
      }

      JsonArray objects = table.getAsJsonArray("odpt:stationTimetableObject");
      if (objects == null)
        continue;

      for (JsonElement obj : objects) {
        JsonObject train = obj.getAsJsonObject();
        String timeStr = train.get("odpt:departureTime").getAsString();
        int hour = Integer.parseInt(timeStr.split(":")[0]);
        if (hour >= 24)
          continue;

        LocalTime depTime =
            LocalTime.parse(timeStr, DateTimeFormatter.ofPattern("HH:mm"));

        if (depTime.isAfter(nowTime)) {
          long diff = java.time.Duration.between(nowTime, depTime).toMinutes();

          if (diff < currentMinDiff) {
            currentMinDiff = diff;

            String dest = "Unknown";
            if (train.has("odpt:destinationStation")) {
              String destId = train.get("odpt:destinationStation")
                                  .getAsJsonArray()
                                  .get(0)
                                  .getAsString();
              dest = destId.substring(destId.lastIndexOf(".") + 1);
            }

            String trainType = "";
            if (train.has("odpt:trainType")) {
              String typeId = train.get("odpt:trainType").getAsString();
              // Local, Expressなどを簡易抽出
              trainType = typeId.substring(typeId.lastIndexOf(".") + 1)
                              .replace("TokyoMetro.", "");
            }

            foundTrain = String.format(
                "%s%s (%s)", trainType.equals("Local") ? "" : trainType + " ",
                timeStr, dest);
          }
        }
      }
    }
    return foundTrain;
  }
}
