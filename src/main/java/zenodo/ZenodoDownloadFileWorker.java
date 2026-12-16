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

import javax.swing.SwingWorker;


/**
 *
 * @author serafeim
 */
public class ZenodoDownloadFileWorker extends SwingWorker<String, Void>{
    private final ZenodoFile file;
    private final LoadingFrame loadingFrame;
    private final String accessToken;
    private final String baseDownloadPath;

    public ZenodoDownloadFileWorker(ZenodoFile file, String baseDownloadPath, String accessToken, LoadingFrame loadingFrame){
        this.file = file;
        this.loadingFrame = loadingFrame;
        this.accessToken = accessToken;
        this.baseDownloadPath = baseDownloadPath;
    }
    
    @Override
    protected String doInBackground() throws Exception {
        
        String localFile = baseDownloadPath + accessToken + "_" + file.getFileName();
        //ZenodoConnection.downloadFile(file, localFile);
        
        return localFile;
    }
    
    @Override
    public void done(){
        loadingFrame.stopLoading();
    }
}
