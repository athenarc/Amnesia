/*
 * Copyright (C) 2015 "IMIS-Athena R.C.",
 * Institute for the Management of Information Systems, part of the "Athena"
 * Research and Innovation Centre in Information, Communication and Knowledge Technologies.
 * [http://www.imis.athena-innovation.gr/]
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package zenodo;

import amnesia.config.OnlineServices;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.MalformedURLException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.json.simple.JSONArray;
import org.json.simple.JSONObject;
import org.json.simple.parser.JSONParser;
import org.json.simple.parser.ParseException;


/**
 * Class executing Zenodo Rest calls.
 *
 * <p>Uses the JDK HTTP client (the old Jersey 1 client is end-of-life). The access token is sent
 * in the Authorization header, never in the URL, and is never logged.</p>
 *
 * @author serafeim
 */
public class ZenodoConnection {
    static String errorMessage = "";

    private static final String API = "https://zenodo.org/api";
    private static final HttpClient CLIENT = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(30))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();

    private static HttpRequest.Builder request(String url, String accessToken) {
        return HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofMinutes(10))
                .header("Authorization", "Bearer " + accessToken);
    }

    private static HttpResponse<String> getJson(String url, String accessToken) throws IOException {
        try {
            return CLIENT.send(request(url, accessToken).header("Accept", "application/json").GET().build(),
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted while contacting Zenodo", e);
        }
    }

    /**
     * Verifies access token given
     * @param accessToken access token to be verified
     * @return
     */
    public static boolean verifyAccessToken(String accessToken){
        OnlineServices.ensureEnabled();
        try {
            return getJson(API + "/deposit/depositions", accessToken).statusCode() == 200;
        } catch (IOException e) {
            errorMessage = "An error occurred connecting of Zenodo";
            return false;
        }
    }

    /**
     * Lists deposition files
     * @param accessToken
     * @return a map containing an increasing id for key and a file in value
     */
    public static Map<Integer, ZenodoFile> getDepositionFiles(String accessToken){
        OnlineServices.ensureEnabled();
        Map<Integer, ZenodoFile> files = new HashMap<>();
        try {
            HttpResponse<String> response = getJson(API + "/deposit/depositions", accessToken);
            if (response.statusCode() != 200) {
                errorMessage = ("Connection to Zenodo failed\n(error code: " + response.statusCode() + ")");
                return null;
            }

            JSONParser parser = new JSONParser();
            JSONArray objArray = (JSONArray)parser.parse(response.body());
            int fileNumb = 0;

            for(Object obj : objArray){
                JSONObject depositionJson = (JSONObject)obj;
                Long id = (Long)depositionJson.get("id");
                //bypass Unsubmitted files
                if(id == null)
                    continue;

                HttpResponse<String> response2 = getJson(API + "/deposit/depositions/" + id, accessToken);
                if (response2.statusCode() != 200) {
                    errorMessage = ("Connection to Zenodo failed\n(error code: " + response2.statusCode() + ")");
                    return null;
                }

                JSONObject depositionJson2 = (JSONObject) parser.parse(response2.body());
                String title = (String)depositionJson2.get("title");
                JSONArray filesArray = (JSONArray)depositionJson2.get("files");

                for(Object fileObj : filesArray){
                    JSONObject fileJson = (JSONObject)fileObj;
                    String filename = (String)fileJson.get("filename");
                    long size = (long)fileJson.get("filesize");
                    String checksum = (String)fileJson.get("checksum");
                    JSONObject links = (JSONObject)fileJson.get("links");
                    String fileId = (String) links.get("download");

                    JSONObject metadata = (JSONObject)depositionJson2.get("metadata");
                    JSONArray keywordsJson = (JSONArray)metadata.get("keywords");
                    String keywords = "";
                    if ( keywordsJson != null){
                        StringBuilder kw = new StringBuilder();
                        for ( int i = 0 ; i < keywordsJson.size() ; i++ ){
                            if (i > 0) {
                                kw.append(',');
                            }
                            kw.append(keywordsJson.get(i).toString());
                        }
                        keywords = kw.toString();
                    }

                    String created =  (String)depositionJson.get("created");
                    String modified = (String)depositionJson.get("modified");

                    ZenodoFile file = new ZenodoFile(filename, title, size, fileId,keywords,created,modified,checksum);
                    files.put(fileNumb, file);
                    fileNumb++;
                }
            }
        } catch (IOException e) {
            errorMessage = "An error occurred connecting of Zenodo";
            return null;
        } catch (ParseException | ClassCastException ex) {
            errorMessage = "An error occurred parsing data from Zenodo";
            return null;
        }

        return files;
    }

    public static String getErrorMessage(){
        return errorMessage;
    }

    /**
     * Downloads a file from Zenodo to the filesystem
     * @param file file from Zenodo to download
     * @param filename path to store downloaded file
     * @throws MalformedURLException
     * @throws IOException
     */
    public static void downloadFile(ZenodoFile file, final String filename,String accessToken)
            throws MalformedURLException, IOException {
        OnlineServices.ensureEnabled();
        // The download link comes from Zenodo's own API response; only follow https links.
        String urlString = file.getRecordId();
        if (urlString == null || !urlString.startsWith("https://")) {
            throw new MalformedURLException("Unexpected Zenodo download link");
        }
        HttpResponse<InputStream> response;
        try {
            response = CLIENT.send(request(urlString, accessToken).GET().build(),
                    HttpResponse.BodyHandlers.ofInputStream());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted while downloading from Zenodo", e);
        }
        try (InputStream in = response.body()) {
            if (response.statusCode() != 200) {
                errorMessage = ("Connection to Zenodo failed\n(error code: " + response.statusCode() + ")");
                throw new IOException(errorMessage);
            }
            Files.copy(in, Paths.get(filename), StandardCopyOption.REPLACE_EXISTING);
        }
    }

    /**
     * Creates a Zenodo deposition
     * @param accessToken
     * @param title
     * @param type
     * @param description
     * @param author
     * @param affiliation
     * @param access
     * @return newly created deposition's id
     */
    public static Long createDeposition(String accessToken,
            String title, String type, String description,
            String author, String affiliation, String access, String keywords){
        OnlineServices.ensureEnabled();

        JSONObject metadataJson = new JSONObject();
        metadataJson.put("title", title);
        metadataJson.put("upload_type", type);
        metadataJson.put("description", description);

        JSONObject creator = new JSONObject();
        creator.put("name", author);
        creator.put("affiliation", affiliation);
        JSONArray creators = new JSONArray();
        creators.add(creator);

        JSONArray keywordsArray = new JSONArray();
        keywordsArray.add(keywords);

        metadataJson.put("creators", creators);
        metadataJson.put("access_right", access);
        metadataJson.put("keywords", keywordsArray);

        JSONObject obj = new JSONObject();
        obj.put("metadata", metadataJson);

        HttpResponse<String> response;
        try {
            response = CLIENT.send(request(API + "/deposit/depositions", accessToken)
                            .header("Content-Type", "application/json")
                            .POST(HttpRequest.BodyPublishers.ofString(obj.toJSONString(), StandardCharsets.UTF_8))
                            .build(),
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (IOException e) {
            errorMessage = "An error occurred connecting of Zenodo";
            return null;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            errorMessage = "Interrupted while contacting Zenodo";
            return null;
        }

        if (response.statusCode() != 201) {
            errorMessage = "Connection to Zenodo failed\n(error code: " + response.statusCode() + ")";
            return null;
        }

        try {
            JSONObject responseJson = (JSONObject) new JSONParser().parse(response.body());
            return (Long)responseJson.get("id");
        } catch (ParseException | ClassCastException ex) {
            errorMessage = "An error occurred parsing data from Zenodo";
            return null;
        }
    }

    /**
     * Adds a new file to a Zenodo deposition
     * @param depositionId
     * @param file
     * @param filename
     * @param accessToken
     * @return true if file added successfully, false otherwise
     */
    public static boolean uploadFileToDeposition(Long depositionId, String file, String filename, String accessToken){
        OnlineServices.ensureEnabled();
        String boundary = "----amnesia" + UUID.randomUUID().toString().replace("-", "");
        try {
            ByteArrayOutputStream body = new ByteArrayOutputStream();
            String safeName = filename.replace("\"", "");
            body.write(("--" + boundary + "\r\n"
                    + "Content-Disposition: form-data; name=\"filename\"\r\n\r\n"
                    + filename + "\r\n").getBytes(StandardCharsets.UTF_8));
            body.write(("--" + boundary + "\r\n"
                    + "Content-Disposition: form-data; name=\"file\"; filename=\"" + safeName + "\"\r\n"
                    + "Content-Type: application/octet-stream\r\n\r\n").getBytes(StandardCharsets.UTF_8));
            body.write(Files.readAllBytes(Path.of(file)));
            body.write(("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));

            HttpResponse<String> response = CLIENT.send(
                    request(API + "/deposit/depositions/" + depositionId + "/files", accessToken)
                            .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                            .POST(HttpRequest.BodyPublishers.ofByteArray(body.toByteArray()))
                            .build(),
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));

            if (response.statusCode() != 201 && response.statusCode() != 406) {
                errorMessage = "Error uploading file to Zenodo";
                return false;
            }
            return true;
        } catch (IOException e) {
            errorMessage = "Error uploading file to Zenodo";
            return false;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            errorMessage = "Error uploading file to Zenodo";
            return false;
        }
    }

    /**
     * Publishes a Zenodo deposition
     * @param depositionId
     * @param accessToken
     * @return true if deposition was published successfully, false otherwise
     */
    public static boolean publishDeposition(Long depositionId, String accessToken){
        OnlineServices.ensureEnabled();
        try {
            HttpResponse<String> response = CLIENT.send(
                    request(API + "/deposit/depositions/" + depositionId + "/actions/publish", accessToken)
                            .POST(HttpRequest.BodyPublishers.noBody())
                            .build(),
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (response.statusCode() != 202) {
                errorMessage = "Error publishing file to Zenodo";
                return false;
            }
            return true;
        } catch (IOException e) {
            errorMessage = "Error publishing file to Zenodo";
            return false;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            errorMessage = "Error publishing file to Zenodo";
            return false;
        }
    }

}
