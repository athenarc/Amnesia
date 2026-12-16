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


import algorithms.flash.*;
import java.util.LinkedHashMap;
import java.util.Collection;
import java.util.Map;
import java.util.ArrayList;
import java.util.Map.Entry;

/**
 *
 * @author serafeim
 */
public class HistoryBuffers{
    private static final float   hashTableLoadFactor = 0.75f;
    private LinkedHashMap<GridNode, Buffer> map = null;
    private int cacheSize = 0;
    
    /**
     * Creates a new LRU cache.
     * @param cacheSize the maximum number of entries that will be kept in this cache.
     */
    public HistoryBuffers (int cacheSize) {
        this.cacheSize = cacheSize;
        int hashTableCapacity = (int)Math.ceil(cacheSize / hashTableLoadFactor) + 1;
        
        map = new LinkedHashMap<GridNode, Buffer>(hashTableCapacity, hashTableLoadFactor, true) {
            private static final long serialVersionUID = 1;
            @Override
            protected boolean removeEldestEntry (Map.Entry<GridNode, Buffer> eldest) {
                return size() > HistoryBuffers.this.cacheSize;
            }
        };
    }
    
    /**
     * Retrieves an entry from the cache.<br>
     * The retrieved entry becomes the MRU (most recently used) entry.
     * @param key the key whose associated value is to be returned.
     * @return    the value associated to this key, or null if no value with this key exists in the cache.
     */
    public synchronized Buffer get (GridNode key) {
        return map.get(key);
    }
    
    public int getSizeOfMap(){
        return map.size();
    }
    
    /**
     * Adds an entry to this cache.
     * The new entry becomes the MRU (most recently used) entry.
     * If an entry with the specified key already exists in the cache, it is replaced by the new entry.
     * If the cache is full, the LRU (least recently used) entry is removed from the cache.
     * @param key    the key with which the specified value is to be associated.
     * @param value  a value to be associated with the specified key.
     */
    public synchronized void put (GridNode key, Buffer value) {
        map.put (key, value);
    }
    
    /**
     * Clears the cache.
     */
    public synchronized void clear() {
        map.clear();
    }
    
    /**
     * Returns the number of used entries in the cache.
     * @return the number of entries currently in the cache.
     */
    public synchronized int usedEntries() {
        return map.size();
    }
    
    /**
     * Returns a <code>Collection</code> that contains a copy of all cache entries.
     * @return a <code>Collection</code> with a copy of the cache content.
     */
    public synchronized Collection<Map.Entry<GridNode, Buffer>> getAll() {
        return new ArrayList<>(map.entrySet());
    }
    
    public GridNode findClosestNode(GridNode node){
        GridNode closestNode = null;
        int bestSize = 0;
        int nodeLenght = node.getTransformation().length;
        int[] nodeTransf = node.getTransformation();
        
        for(Entry<GridNode, Buffer> entry : this.map.entrySet()){
            GridNode hnode = entry.getKey();
            int[] hnodeTrasnf = hnode.getTransformation();
            boolean isValid = true;
            
            for(int i=0; i<nodeLenght; i++){
                if(hnodeTrasnf[i] > nodeTransf[i]){
                    isValid = false;
                    break;
                }
            }
            
            if(isValid){
                if((closestNode == null) || (entry.getValue().getSize() < bestSize)){
                    closestNode = hnode;
                    bestSize = entry.getValue().getSize();
                }
            }  
        }
        
        return closestNode;
    }
    
} // end class LRUCache