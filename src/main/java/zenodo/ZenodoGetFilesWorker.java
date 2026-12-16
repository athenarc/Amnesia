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

import java.util.Map;
import javax.swing.SwingWorker;


/**
 * Swing worker that retrieves files' info from Zenodo
 * @author serafeim
 */
public class ZenodoGetFilesWorker extends SwingWorker<Map<Integer, ZenodoFile>, Void>{
    private final String accessToken;
    private final LoadingFrame loadingFrame;
    Map<Integer, ZenodoFile> files;
    
    public ZenodoGetFilesWorker(String accessToken, LoadingFrame loadingFrame){
        this.accessToken = accessToken;
        this.loadingFrame = loadingFrame;
    }
    
    @Override
    protected Map<Integer, ZenodoFile> doInBackground() throws Exception {
        
        //get deposition files for this access token
        files = ZenodoConnection.getDepositionFiles(accessToken);
        
        return files;
    }
    
    @Override
    public void done(){
        this.loadingFrame.stopLoading();
        if (files == null){
            //ErrorWindow.showErrorWindow(ZenodoConnection.getErrorMessage());
        }
    }
}
