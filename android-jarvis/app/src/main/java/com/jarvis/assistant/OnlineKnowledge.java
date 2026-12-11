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
            String query = URLEncoder.encode(question, "UTF-8");

            URL url = new URL(
                "https://en.wikipedia.org/w/api.php"
                + "?action=query"
                + "&generator=search"
                + "&gsrsearch=" + query
                + "&gsrlimit=1"
                + "&prop=extracts"
                + "&exintro=1"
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

                String key = pages.keys().next();

                String extract = pages.getJSONObject(key)
                    .optString("extract", "");

                return extract.length() > 1200
                    ? extract.substring(0, 1200)
                    : extract;
            }

        } catch (Exception e) {
            return "";
        } finally {
            if (connection != null)
                connection.disconnect();
        }
    }
}
