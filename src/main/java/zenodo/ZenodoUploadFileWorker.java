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
 *
 * @author serafeim
 */
public class ZenodoUploadFileWorker extends SwingWorker<Void, Void>{
    Map<String, String> args;
    String accessToken;
    String file;
    LoadingFrame loadingFrame;
    String errorMessage = null;
    
    public ZenodoUploadFileWorker(Map<String, String> args, String file, String accessToken, LoadingFrame loadingFrame){
        this.args = args;
        this.accessToken = accessToken;
        this.file = file;
        this.loadingFrame = loadingFrame;
    }
    
    @Override
    protected Void doInBackground() throws Exception {
        
        //crete deposition
        /*Long depositionId = ZenodoConnection.createDeposition(accessToken, 
                args.get("title"), 
                args.get("type"), 
                args.get("description"), 
                args.get("author"), 
                args.get("affiliation"), 
                args.get("access"));
        if(depositionId == null){
            errorMessage = ZenodoConnection.getErrorMessage();
            return null;
        }
        
        //upload file to deposition
        if(!ZenodoConnection.uploadFileToDeposition(depositionId, 
                file, 
                args.get("filename"), 
                accessToken)){
            errorMessage = ZenodoConnection.getErrorMessage();
            return null;
        }
        
        //publish deposition
        if(!ZenodoConnection.publishDeposition(depositionId, accessToken)){
            errorMessage = ZenodoConnection.getErrorMessage();
            return null;
        }*/
        
        return null;
    }
    
    @Override
    public void done(){
        loadingFrame.stopLoading();
         if (errorMessage != null){
            //ErrorWindow.showErrorWindow(ZenodoConnection.getErrorMessage());
        }
    }
}
