package com.jarvis.assistant;

import java.net.URL;
import java.net.URLEncoder;
import java.net.HttpURLConnection;
import java.io.InputStream;
import java.io.ByteArrayOutputStream;
import org.json.JSONObject;
import org.json.JSONArray;

public class OnlineKnowledge {

    public static String search(String question) {
        HttpURLConnection connection = null;

        try {
            String subject = question.replaceFirst("(?i)^(who (is|was)|what (is|was)|tell me about|define)\\s+", "").replaceAll("[?.!]+$", "");
            String query = URLEncoder.encode(subject, "UTF-8");

            URL url = new URL(
                "https://en.wikipedia.org/w/api.php"
                + "?action=query"
                + "&generator=search"
                + "&gsrsearch=" + query
                + "&gsrlimit=3&gsrnamespace=0"
                + "&prop=extracts"
                + "&exintro=1&exlimit=3&exchars=1200"
                + "&explaintext=1"
                + "&format=json"
            );

            connection = (HttpURLConnection) url.openConnection();
            connection.setConnectTimeout(5000);
            connection.setReadTimeout(5000);
            connection.setRequestProperty(
                "User-Agent", "PersonalJarvisAndroid/2.0");

            try (InputStream in = connection.getInputStream();
                 ByteArrayOutputStream out = new ByteArrayOutputStream()) {

                byte[] buffer = new byte[4096];
                int length;

                while ((length = in.read(buffer)) != -1) {
                    out.write(buffer, 0, length);
                }

                JSONObject json = new JSONObject(
                    out.toString("UTF-8"));

                JSONObject pages = json
                    .getJSONObject("query")
                    .getJSONObject("pages");

                java.util.ArrayList<JSONObject> ranked = new java.util.ArrayList<>();
                java.util.Iterator<String> keys = pages.keys();
                while (keys.hasNext()) ranked.add(pages.getJSONObject(keys.next()));
                ranked.sort((a,b) -> Integer.compare(a.optInt("index", 999), b.optInt("index", 999)));
                StringBuilder evidence = new StringBuilder();
                for (JSONObject page : ranked) {
                    String extract = page.optString("extract", "");
                    if (!extract.isEmpty()) evidence.append(page.optString("title")).append(": ").append(extract).append("\n");
                }
                return evidence.toString();
            }

        } catch (Exception e) {
            return "";
        } finally {
            if (connection != null)
                connection.disconnect();
        }
    }
}
