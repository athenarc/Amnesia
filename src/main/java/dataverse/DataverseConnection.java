/*
 * To change this license header, choose License Headers in Project Properties.
 * To change this template file, choose Tools | Templates
 * and open the template in the editor.
 */
package dataverse;

import amnesia.config.OnlineServices;
import amnesia.security.SafeFiles;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.net.HttpURLConnection;
import java.net.MalformedURLException;
import java.net.URL;
import java.net.URLConnection;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.Map;
import java.util.zip.ZipInputStream;
import org.apache.commons.io.IOUtils;
import org.json.simple.JSONArray;
import org.json.simple.JSONObject;
import org.json.simple.parser.JSONParser;
import org.json.simple.parser.ParseException;

/**
 *
 * @author Nikos
 */
public class DataverseConnection {
    private static final String LINE_FEED = "\r\n";
    private static final String charset = "UTF-8";
    // One object per request: two transfers at the same time must not share them.
    private final String boundary = "----amnesia" + UUID.randomUUID().toString().replace("-", "");
    private final HttpURLConnection httpConn;
    private OutputStream outputStream;
    private PrintWriter writer;

    private DataverseConnection(String url, String token) throws IOException {
        this.httpConn = (HttpURLConnection) new URL(url).openConnection();
        this.httpConn.addRequestProperty("X-Dataverse-key", token);
    }

    /** The token and the data would be readable on the way to any other address. */
    static String secure(String server) {
        if(server == null || !server.trim().toLowerCase(Locale.ROOT).matches("https://[^/].*")){
            throw new IllegalArgumentException("The address of the Dataverse server must start with https://");
        }
        String address = server.trim();
        while(address.endsWith("/")){
            address = address.substring(0, address.length() - 1);
        }
        return address;
    }

    private static String parameter(String value) {
        return URLEncoder.encode(value.trim(), StandardCharsets.UTF_8);
    }
    
    public static  List<DataverseFile> getDataverseFiles(String s_url, String token, String persistent_id) throws MalformedURLException, IOException, ParseException{
        OnlineServices.ensureEnabled();
        return files(secure(s_url), token, persistent_id);
    }

    static List<DataverseFile> files(String address, String token, String persistent_id) throws IOException, ParseException{
        List<DataverseFile> files = new ArrayList();
        DataverseConnection connection = new DataverseConnection(address+"/api/datasets/:persistentId/versions?persistentId="+parameter(persistent_id), token);
        connection.httpConn.setRequestMethod("GET");
//        outputStream = httpConn.getOutputStream();+

        
        List<String> response = connection.finish(false,null,"get");
        
        amnesia.config.DebugOutput.println("SERVER REPLIED:");

        for (String line : response) {
            amnesia.config.DebugOutput.println(line);
        }
        
        JSONParser parser = new JSONParser();
        JSONObject jsonResponse = (JSONObject) parser.parse(response.get(0));
        
        JSONArray jsonData = (JSONArray) jsonResponse.get("data");
        JSONArray jsonfiles = (JSONArray) ((JSONObject) jsonData.get(0)).get("files");
        
        amnesia.config.DebugOutput.println("Files "+jsonfiles.toString());
        
        if(jsonfiles.size() > 0){
            for(int i=0; i<jsonfiles.size(); i++){
                JSONObject jsonFile = (JSONObject) ((JSONObject) jsonfiles.get(i)).get("dataFile");
                JSONArray jsonCategories = (JSONArray) ((JSONObject) jsonfiles.get(i)).get("categories");
                files.add(new DataverseFile(jsonFile,jsonCategories));
            }
            return files;
        }
        else{
            return null;
        }
        
    }
    
    public static boolean downloadFile(String s_url, String token, String path,DataverseFile file) throws MalformedURLException, IOException{
        OnlineServices.ensureEnabled();
        return download(secure(s_url), token, path, file);
    }

    static boolean download(String address, String token, String path,DataverseFile file) throws IOException{
        String url;
        if(file.getPersistentId() != null && !file.getPersistentId().trim().isEmpty()){
            url = address+"/api/access/datafile/:persistentId/?persistentId="+parameter(file.getPersistentId());
        }
        else{
            url = address+"/api/access/datafile/"+file.getDatasetId();
        }
        DataverseConnection connection = new DataverseConnection(url, token);
        connection.httpConn.setRequestMethod("GET");
        
        // The name comes from the remote server: keep it inside the session folder.
        List<String> response = connection.finish(true, SafeFiles.resolve(path, file.getFileName()).getPath(), "get");
        amnesia.config.DebugOutput.println("SERVER REPLIED:");

        for (String line : response) {
            amnesia.config.DebugOutput.println(line);
        }
        
        if(connection.httpConn.getResponseCode() == HttpURLConnection.HTTP_OK){
            return true;
        }
        else{
            return false;
        }
    }
    
    public static boolean uploadFile(String s_url, String token, String persistent_id, String path, String description) throws IOException{
        OnlineServices.ensureEnabled();
        return upload(secure(s_url), token, persistent_id, path, description);
    }

    static boolean upload(String address, String token, String persistent_id, String path, String description) throws IOException{
        DataverseConnection connection = new DataverseConnection(address+"/api/datasets/:persistentId/add?persistentId="+parameter(persistent_id), token);
        connection.httpConn.setRequestMethod("POST");
        connection.httpConn.setDoOutput(true); // indicates POST method
        connection.httpConn.setRequestProperty("Content-Type",
                "multipart/form-data;boundary=" + connection.boundary);
        connection.outputStream = connection.httpConn.getOutputStream();
        connection.writer = new PrintWriter(new OutputStreamWriter(connection.outputStream, charset),
                true);
        
        JSONObject jsondata = new JSONObject();
        JSONArray categories = new JSONArray();
        jsondata.put("description", description);
        jsondata.put("directoryLabel", "");
        
        categories.add("Data");
        jsondata.put("categories",categories);
        jsondata.put("restrict", "false");
        
        
        
        connection.addFormField("jsonData", jsondata.toString(),"text/plain;");
        amnesia.config.DebugOutput.println("json data "+jsondata.toString());
        File data = new File(path);
        amnesia.config.DebugOutput.println("path "+path);
        connection.addFilePart("file", data);
        
        List<String> response = connection.finish(false,null,"post");
        
        amnesia.config.DebugOutput.println("SERVER REPLIED:");

        for (String line : response) {
            amnesia.config.DebugOutput.println(line);
        }
        
        if(connection.httpConn.getResponseCode() == HttpURLConnection.HTTP_OK){
            return true;
        }
        else{
            return false;
        }
        
    }
    
    private List<String> finish(boolean getFile, String path, String method) throws IOException { //D:\tests
        List<String> response = new ArrayList<String>();
        
        if(method.toLowerCase().equals("post")){
            writer.append(LINE_FEED).flush();
            writer.append("--" + boundary + "--").append(LINE_FEED);
            writer.close();
        }
 
        // checks server's status code first
        int status = httpConn.getResponseCode();
        if (status == HttpURLConnection.HTTP_OK) {
            if(getFile){
                Files.copy(httpConn.getInputStream(), Paths.get(path),StandardCopyOption.REPLACE_EXISTING);
                response.add("Downloaded file successfully");
            }
            else{
                BufferedReader reader = new BufferedReader(new InputStreamReader(
                        httpConn.getInputStream(), StandardCharsets.UTF_8));
                String line = null;
                while ((line = reader.readLine()) != null) {
                    response.add(line);
                }
                reader.close();
            }
            httpConn.disconnect();
        } else {
            amnesia.config.DebugOutput.println("Response "+httpConn.getResponseMessage());
            BufferedReader reader = new BufferedReader(new InputStreamReader(
                    httpConn.getErrorStream()));
            String line = null;
            while ((line = reader.readLine()) != null) {
                response.add(line);
            }
            reader.close();
            httpConn.disconnect();
            amnesia.config.DebugOutput.println(response);
            throw new IOException("Server returned non-OK status: " + status);
        }
 
        return response;
    }
    
     private void addFormField(String name, String value, String contentType) {
        writer.append("--" + boundary).append(LINE_FEED);
        writer.append("Content-Disposition: form-data; name=\"" + name + "\"")
                .append(LINE_FEED);
        writer.append("Content-Type: "+ contentType+ " charset=" + charset).append(
                LINE_FEED);
        writer.append(LINE_FEED);
        writer.append(value).append(LINE_FEED);
        writer.flush();
    }
 
    /**
     * Adds a upload file section to the request
     * @param fieldName name attribute in <input type="file" name="..." />
     * @param uploadFile a File to be uploaded
     * @throws IOException
     */
    private void addFilePart(String fieldName, File uploadFile)
            throws IOException {
        String fileName = uploadFile.getName();
        amnesia.config.DebugOutput.println("Name "+fileName+" path "+uploadFile.getAbsolutePath());
        writer.append("--" + boundary).append(LINE_FEED);
        writer.append(
                "Content-Disposition: form-data; name=\"" + fieldName
                        + "\"; filename=\"" + fileName + "\"")
                .append(LINE_FEED);
        if(URLConnection.guessContentTypeFromName(fileName)!=null){
            writer.append(
                    "Content-Type: "
                            + URLConnection.guessContentTypeFromName(fileName))
                    .append(LINE_FEED);
        }
        else{
            writer.append(
                    "Content-Type: "
                            + "text/csv")
                    .append(LINE_FEED);
        }
        writer.append("Content-Transfer-Encoding: binary").append(LINE_FEED);
        writer.append(LINE_FEED);
        writer.flush();
        
        FileInputStream inputStream = new FileInputStream(uploadFile);
        byte[] buffer = new byte[4096];
        int bytesRead = -1;
        while ((bytesRead = inputStream.read(buffer)) != -1) {
            outputStream.write(buffer, 0, bytesRead);
        }
        outputStream.flush();
        inputStream.close();

        writer.append(LINE_FEED);
        writer.flush(); 
        
    }
}
