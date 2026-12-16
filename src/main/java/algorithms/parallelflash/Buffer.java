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
package algorithms.parallelflash;

import java.util.HashMap;
import algorithms.flash.*;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ForkJoinPool;
import data.Data;
import hierarchy.Hierarchy;
import java.util.Map.Entry;

/**
 * A frequency set
 * @author serafeim
 */
public class Buffer {
    Data data = null;
    Map<Integer, Hierarchy> hierarchies = null;
    Map<GeneralizedRow, Integer> frequencies = new HashMap<>();
    int counterTimes = -1;
    
    public Buffer(Data _data,  Map<Integer, Hierarchy> _hierarchies){
        hierarchies = _hierarchies;
        data = _data;
    }
    
    /**
     * computes the frequency set for the specified root graph node
     * @param node the node
     * @param qidColumns
     * @param pool
     * @param parallelism
     */
    public void compute(GridNode node, int[] qidColumns, ForkJoinPool pool, int parallelism){
        int datasetLength = data.getDataLenght();
        int numberOfThreads = (datasetLength < parallelism) ? datasetLength : parallelism;
        int splitSize = (datasetLength % numberOfThreads == 0) ? datasetLength / numberOfThreads : datasetLength / numberOfThreads + 1;
                
        Worker worker = null;
        for(Entry<Integer, Hierarchy> h : this.hierarchies.entrySet()){
            h.getValue().createLevelsMap();
        }
        for (int i = 0; i < datasetLength; i += splitSize){
            int start = i;
            int end = (splitSize < datasetLength - i) ? i + splitSize : datasetLength;
                        
            worker = new Worker(data,hierarchies,node,null,null,null,qidColumns,start,end,worker,i);
            pool.execute(worker);
        }
        
        //wait all threads to finish
        for (Worker w = worker; w != null; w = w.nextJoin){       
            mergeMaps(this.frequencies, w.join());
        }
        
//        for(Entry<GeneralizedRow,Integer> entry : this.frequencies.entrySet()){
//            amnesia.config.DebugOutput.println("Root Node "+node+"Row "+entry.getKey()+", freq : "+entry.getValue());
//        }
    }
    
    /**
     * Determines if the frequency set is k-Anonymous with respect to k
     * @param k the parameter k of k-Anonymity
     * @return true if the frequency set is k-Anonymous, false otherwise
     */
    public boolean isKAnonymous(int k){
        boolean isAnonymous = true;
        
        for(GeneralizedRow distinctRow : frequencies.keySet()){
            Integer count = frequencies.get(distinctRow);
            if(count < k){
                isAnonymous = false;
                break;
            }
        }
        
        return isAnonymous;
    }
    
    
    GeneralizedRow[] convertKeyset(Buffer parentNodeBuffer){
        //convert parentNodeBuffer's keyset to array for concurrent access
        Set<GeneralizedRow> keyset = parentNodeBuffer.getFrequencies().keySet();
        return keyset.toArray(new GeneralizedRow[keyset.size()]);
    }
    
    /**
     * Computes frequency set from the parent's frequency set (for non-root nodes)
     * @param node a generalization graph node
     * @param parentNode
     * @param parentNodeBuffer
     * @param qidColumns
     * @param pool
     * @param parallelism
     */
    public void compute(GridNode node, GridNode parentNode, Buffer parentNodeBuffer, int[] qidColumns, ForkJoinPool pool, int parallelism) {
        long computeStartTime = System.currentTimeMillis();
        GeneralizedRow[] keysetArray = convertKeyset(parentNodeBuffer);
        
        //compute parameters for splitting
        int datasetLength = keysetArray.length;
        int numberOfThreads = (datasetLength < parallelism) ? datasetLength : parallelism;
        int splitSize = (datasetLength % numberOfThreads == 0) ? datasetLength / numberOfThreads : datasetLength / numberOfThreads + 1;
        
        Worker worker = null;
        for(Entry<Integer, Hierarchy> h : this.hierarchies.entrySet()){
            h.getValue().createLevelsMap();
        }
        for (int i = 0; i < datasetLength; i += splitSize){
            int start = i;
            int end = (splitSize < datasetLength - i) ? i + splitSize : datasetLength;
            worker = new Worker(data,hierarchies,node,parentNode,parentNodeBuffer,keysetArray,qidColumns,start,end,worker,i);
            pool.execute(worker);
        }
        
        long waitTime = System.currentTimeMillis();
         counterTimes ++;
        //wait all threads to finish
        for (Worker w = worker; w != null; w = w.nextJoin){
            mergeMaps(this.frequencies, w.join());
        }
        
//        for(Entry<GeneralizedRow,Integer> entry : this.frequencies.entrySet()){
//            amnesia.config.DebugOutput.println("Node "+node+"Row "+entry.getKey()+", freq : "+entry.getValue());
//        }
    }
    
    public int getSize(){
        return this.frequencies.size();
    }
    
    /**
     * Getter of frequencies map
     * @return frequencies map
     */
    public Map<GeneralizedRow, Integer> getFrequencies() {
        return frequencies;
    }
    
    private void mergeMaps(Map<GeneralizedRow, Integer> mainMap,
        Map<GeneralizedRow, Integer> secondaryMap){

        for(GeneralizedRow gRow : secondaryMap.keySet()){
            Integer mainMapValue = mainMap.get(gRow);
            
            if(mainMapValue == null){
                mainMap.put(gRow, secondaryMap.get(gRow));
            }
            else{
                mainMap.put(gRow, secondaryMap.get(gRow) + mainMapValue);
            }
        }
    }
    
}
