package org.example;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Random;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class Main {

    private static final String BASE_URL = "https://leon.bet";

    private static final String SPORTS_URL = "/api-2/betline/sports?ctag=en-US&flags=urlv2";

    private static final String LEAGUE_URL = "/api-2/betline/events/all?ctag=en-US&leagueId=";
    private static final String MATCH_URL = "/api-2/betline/event/all?ctag=en-US&eventId=";
    private static final List<String> TARGET_SPORTS = List.of("Football", "Tennis", "Ice Hockey", "Basketball");
    private static final int MIN_PAUSE = 500;
    private static final int MAX_PAUSE = 500;

    private final HttpClient client = HttpClient.newHttpClient();
    private final ObjectMapper mapper = new ObjectMapper();
    private final ExecutorService executor = Executors.newFixedThreadPool(3);
    private final Object lock = new Object();

    public static void main(String[] args) {
        new Main().start();
    }

    public void start() {
        try {
            String json = safeFetch(BASE_URL + SPORTS_URL);
            JsonNode sportsArray = mapper.readTree(json);

            for (JsonNode sport : sportsArray) {
                String sportName = sport.get("name").asText();
                if (TARGET_SPORTS.contains(sportName)) {

                    for (JsonNode region : sport.get("regions")) {
                        for (JsonNode league : region.get("leagues")) {
                            if (league.get("top").asBoolean()) {

                                long leagueId = league.get("id").asLong();
                                String leagueName = league.get("name").asText();
                                executor.submit(() -> processLeague(sportName, leagueName, leagueId));
                            }
                        }
                    }
                }
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
        executor.shutdown();
    }

    private void processLeague(String sportName, String leagueName, long leagueId) {
        try {
            String json =
                    safeFetch(BASE_URL + LEAGUE_URL + leagueId +
                                    "&hideClosed=true&flags=reg,urlv2,orn2,mm2,rrc,nodup");
            JsonNode events = mapper.readTree(json).get("events");
            for (int i = 0; i < Math.min(2, events.size()); i++) {
                JsonNode event = events.get(i);
                long eventId = event.get("id").asLong();
                String matchJson = safeFetch(BASE_URL + MATCH_URL + eventId +
                                        "&flags=reg,urlv2,orn2,mm2,rrc,nodup,smgv2,outv2,wd3");
                printMatchData(sportName, leagueName, event, matchJson);
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private void printMatchData(String sport, String league, JsonNode event, String matchJson) throws Exception {
        JsonNode fullMatch = mapper.readTree(matchJson);

        String time = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
                .withZone(ZoneId.of("UTC"))
                .format(Instant.ofEpochMilli(event.get("kickoff").asLong())) + " UTC";

        synchronized (System.out) {
            System.out.println(sport + ", " + league);
            System.out.println("\t" + event.get("name").asText() + ", " + time + ", " + event.get("id").asText());

            for (JsonNode market : fullMatch.get("markets")) {
                System.out.println("\t\t" + market.get("name").asText());
                for (JsonNode runner : market.get("runners")) {
                    System.out.println(
                            "\t\t\t" +
                                    runner.get("name").asText() + ", " +
                                    runner.get("price").asText() + ", " +
                                    runner.get("id").asText());
                }
            }
            System.out.println();
        }
    }

    private String safeFetch(String url) {
        //I add this block of code for prevent hitting the server at the same time.
        //Because I was blocked for 24 hours one time.
        synchronized (lock) {
            try {
                Thread.sleep(MIN_PAUSE + new Random().nextInt(MAX_PAUSE));
            } catch (InterruptedException e) {
                throw new RuntimeException(e);
            }
        }

        try {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36")
                    .header("Referer", BASE_URL + "/")
                    .GET().build();
            return client.send(request, HttpResponse.BodyHandlers.ofString()).body();
        } catch (Exception e) {
            return "{}";
        }

    }
}