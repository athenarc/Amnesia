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

/**
 *
 * @author serafeim
 */
public class ZenodoFile {
    String fileName;
    String title;
    String keywords;
    String created;
    String modified;
    String checksum;
    String percentage ;
    long filesize;
    String recordId;
    
    public ZenodoFile(String _fileName, String _title, long _size, String _recordId, String _keywords, String _created, String _modified, String _checksum){
        this.fileName = _fileName;
        this.title = _title;
        this.filesize = _size;
        this.recordId = _recordId;
        this.keywords = _keywords;
        this.created = _created;
        this.modified = _modified;
        this.checksum = _checksum;
        this.percentage = null;
    }
    
    public String getDownloadLink(){
        return "https://zenodo.org/record/" + this.recordId + "/files/" + this.fileName;
    }
    
    @Override
    public String toString() {
        return fileName + " (" + title + ")";
    }
    
    public String toTooltip(){
        return "<html>size: " + round(filesize / 1000000.0, 2)  + " MB</html>";
    }
    
    public static double round(double value, int places) {
        if (places < 0) throw new IllegalArgumentException();
        
        long factor = (long) Math.pow(10, places);
        value = value * factor;
        long tmp = Math.round(value);
        return (double) tmp / factor;
    }

    //////////////////////////////////////////get///////////////////////////////
    public String getFileName() {
        return fileName;
    }

    public String getTitle() {
        return title;
    }

    public long getFilesize() {
        return filesize;
    }

    public String getRecordId() {
        return recordId;
    }

    public String getKeywords() {
        return keywords;
    }

    public String getCreated() {
        return created;
    }

    public String getModified() {
        return modified;
    }


    public String getPercentage() {
        return percentage;
    }

    public String getChecksum() {
        return checksum;
    }
    
    
    
    /////////////////////////////set////////////////////////////////////////////

    public void setPercentage(String percentage) {
        this.percentage = percentage;
    }
    
    
    
}
