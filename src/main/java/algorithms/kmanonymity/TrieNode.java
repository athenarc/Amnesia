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
package algorithms.kmanonymity;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 *
 * @author serafeim
 */
public class TrieNode {
    
    double value;
    int support = 0;
    Map<Double, TrieNode> children = new TreeMap<>(Collections.reverseOrder());
    boolean isLeaf = false;
    TrieNode parent = null;
    
    public TrieNode() {}
    
    public TrieNode(double value){
        this.value = value;
    }
    
    public int getSupport(){
        return support;
    }

    public double getValue() {
        return value;
    }

    public Map<Double, TrieNode> getChildren() {
        return children;
    }

    public boolean isLeaf() {
        return isLeaf;
    }
    
    @Override
    public String toString(){
        return "[" + value  + " ( " + support + " )]";
    }
    
    public void setLeaf(boolean value){
        isLeaf = value;
    }
    
    public void addChild(Double value, TrieNode node){
        children.put(value, node);
        isLeaf = false;
    }
    
    public void setParent(TrieNode _parent){
        parent = _parent;
    }

    public TrieNode getParent(){
        return parent;
    }
    
    public List<Double> getItemset(){
        List<Double> path = new ArrayList<>();
        path.add(this.value);
        TrieNode _parent = parent;
        
        while(_parent.getValue() != -1){
            path.add(_parent.value);
            _parent = _parent.getParent();
        }
        
        return path;
    }
    
}
