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
package dictionary;

import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Set;
import java.util.TreeMap;

/**
 * A dictionary for a string attribute
 * @author serafeim
 */
public class DictionaryString {
    public Map<Integer, String> idToString = null;
    private Map<String,Integer> stringToId = null;
    
    
    public DictionaryString(){
        idToString = new TreeMap<Integer,String>();
        stringToId = new TreeMap<String,Integer>();
       
    }
    
    public DictionaryString(DictionaryString d){
        this.idToString =  new TreeMap<Integer,String>(d.idToString);
        this.stringToId = new TreeMap<String,Integer>(d.stringToId);
    }
    
    /**
     * Ids of the labels of ranges start here. Labels are stored in the same column as values that
     * were not changed, so their ids must never be equal to a value of the dataset (checked in
     * DiskData.verifyAnonymized).
     */
    public static final int FIRST_LABEL_ID = -2000000000;
    public static final int LAST_LABEL_ID = -1900000000;

    /** The next unused id for the label of a range. */
    public int nextLabelId(){
        Integer last = ((TreeMap<Integer,String>) idToString).floorKey(LAST_LABEL_ID);
        return last == null || last < FIRST_LABEL_ID ? FIRST_LABEL_ID : last + 1;
    }

    /**
     * Assign id to string
     * @param key key
     * @param value string value
     */
    public void putIdToString(Integer key, String value){
        idToString.put(key, value);
    }
    
    /**
     * Gets string for the specified key
     * @param key key
     * @return string associated with key
     */
    public String getIdToString(Integer key){
        return idToString.get(key);
    }
    
    /**
     * Assign string to id
     * @param key key 
     * @param value string value
     */
    public void putStringToId(String key, Integer value){
        stringToId.put(key, value);
    }
    
    /**
     * Gets id for the specified string
     * @param key id
     * @return string value
     */
    public Integer getStringToId(String key){
        return stringToId.get(key);
    }
    
    
    /**
     * if string is present in the dictionary
     * @param key the string value
     * @return true if present, false otherwise
     */
    public boolean containsString(String key){
        return stringToId.containsKey(key);
    }
    
    public boolean containsId(Integer id){
        return this.idToString.containsKey(id);
    }
    
    /**
     * Checks if this dictionary is subset of another one
     * @param dict2 the other dictionary
     * @return returns null if this dictionary is subset of dict2, otherwise 
     * the first string that is not present in hierarchy's dictionary
     */
    public String isSubsetOf(DictionaryString dict2){
        
        Set<String> dict2Keyset = dict2.getKeyset();
        for(String s : this.stringToId.keySet()){
            if(!dict2Keyset.contains(s)){
                return s;
            }
        }
        
        return null;
    }
    
    /**
     * Get the set of strings in the dictionary
     * @return the set of dictionary's strings 
     */
    public Set<String> getKeyset(){
        return this.stringToId.keySet();
    }
    
    public void remove(int id){
        String key = this.idToString.get(id);
        if(key != null){
            this.idToString.remove(id);
            this.stringToId.remove(key);
        }
    }
    
    public int getMaxUsedId(){
        if(this.idToString.isEmpty() && this.stringToId.isEmpty()){
            return -1;
        }
        return Collections.max(this.idToString.entrySet(),new Comparator<Map.Entry<Integer, String>>() {

            @Override
            public int compare(Entry<Integer, String> o1, Entry<Integer, String> o2) {
                if(o1.getKey() == 2147483646 && o2.getKey()== 2147483646){
                    return 0;
                }
                else if(o1.getKey() == 2147483646){
                    return 0;
                }
                else if(o1.getKey() == 2147483646){
                    return 1;
                }
                else{
                   return o1.getKey().compareTo(o2.getKey());
                }
            }
        }).getKey();
    }

    public Map<Integer, String> getIdToString() {
        return idToString;
    }

    public Map<String, Integer> getStringToId() {
        return stringToId;
    }
    
    public void update(Integer id, String newValue){
        this.remove(id);
        this.putIdToString(id, newValue);
        this.putStringToId(newValue, id);
    }
    
    public void replace(String value, Integer id, Integer oldId){
        this.remove(oldId);
        this.putIdToString(id, value);
        this.putStringToId(value, id);
    }
    
    public boolean isEmpty(){
        return this.idToString.isEmpty() && this.stringToId.isEmpty();
    }
    
    public void print() {
        for(Entry<Integer,String> entry : this.idToString.entrySet()){
            amnesia.config.DebugOutput.println("Id "+entry.getKey()+" -> "+entry.getValue());
        }
    }
    
    
}
