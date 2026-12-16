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
package hierarchy.distinct;

import exceptions.LimitException;
import com.fasterxml.jackson.annotation.JsonView;
import controller.AppCon;
import data.Data;
import data.DiskData;
import data.RelSetData;
import data.SETData;
import dictionary.DictionaryString;
import graph.Edge;
import graph.Graph;
import graph.Node;
import hierarchy.Hierarchy;
import hierarchy.NodeStats;
import hierarchy.ranges.HierarchyImplRangesDate;
import hierarchy.ranges.RangeDate;
import hierarchy.ranges.RangeDouble;
import java.io.BufferedReader;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.io.UnsupportedEncodingException;
import java.nio.charset.StandardCharsets;
import java.text.ParseException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;
import jsoninterface.View;
import org.json.simple.JSONArray;
import org.json.simple.JSONObject;
import org.json.simple.parser.JSONParser;


/**
 *
 * @author jimakos
 */
public class HierarchyImplString implements Hierarchy<Double> {
    String inputFile = null;
    String name = null;
    String nodesType = null;
    String hierarchyType = "distinct";
    int height = -1;
    BufferedReader br = null;
    //@JsonView(View.Hier.class)
    Double root = null;
    static DictionaryString dict = null;
    int counterNodes = 0;
    DictionaryString dictData = null;
    
    int levelFlash = -1;
    // key: thread id, value: level
    Map<Integer,Integer> levelpFlash = Collections.synchronizedMap(new HashMap());
    
    //@JsonView(View.Hier.class)
    Map<Double, List<Double>> children = null;
    Map<Double, NodeStats> stats = null;    
    Map<Double, Double> parents = null;
//    Map<String, List<String>> siblings = new HashMap<>();
    //@JsonView(View.Hier.class)
    Map<Integer, ArrayList<Double>> allParents = null;
    Map<Integer, List<Integer>> allParentIds = null;
    
    Map<Integer, Integer> parentsInteger = null;

    
    
    public HierarchyImplString(String inputFile,DictionaryString dictData){
        this.inputFile = inputFile;
        this.dictData = dictData;
        
        children = new HashMap<>();
        stats = new HashMap<>();
        parents = new HashMap<>();
//    Map<String, List<String>> siblings = new HashMap<>();
        if(dict == null){
            dict = new DictionaryString();
        }
        allParents = new HashMap<>();
        allParentIds = new HashMap<>();
        parentsInteger = null;
        
    }
    
    public HierarchyImplString(String _name, String _nodesType,DictionaryString dictData){
        this.name = _name;
        this.nodesType = _nodesType;
        this.dictData = dictData;
//        this.hierarchyType = "distinct";
        
        children = new HashMap<>();
        stats = new HashMap<>();
        parents = new HashMap<>();
//    Map<String, List<String>> siblings = new HashMap<>();
        if(dict == null){
            dict = new DictionaryString();
        }
        allParents = new HashMap<>();
        allParentIds = new HashMap<>();
        parentsInteger = null;
    }

    public void setNodesType(String nodesType) {
        this.nodesType = nodesType;
    }
    
    @Override
    public void loadJson() throws LimitException {
        try {
            JSONParser parser = new JSONParser();
            JSONObject  obj = (JSONObject) parser.parse(new FileReader(this.inputFile)); 
            
            /*Parse metadata*/
            this.name = (String) obj.get("name");
            this.nodesType = ((String)obj.get("type")).replace("decimal", "double");
            this.height = ((Long) obj.get("height")).intValue();
            this.hierarchyType = (String) obj.get("hierType");
            
            /*Initialise str dictionary */
            int strCount;
            if(dictData.isEmpty() && dict.isEmpty()){
                amnesia.config.DebugOutput.println("Both empty");
                strCount = 1;
            }
            else if(!dictData.isEmpty() && !dict.isEmpty()){
                amnesia.config.DebugOutput.println("Both have values");
                if(dictData.getMaxUsedId() > dict.getMaxUsedId()){
                    strCount = dictData.getMaxUsedId()+1;
                }
                else{
                    strCount = dict.getMaxUsedId()+1;
                }
            }
            else if(dictData.isEmpty()){
                amnesia.config.DebugOutput.println("Dict data empty");
                strCount = dict.getMaxUsedId()+1;
            }
            else{
                amnesia.config.DebugOutput.println("Dict hier empty");
                strCount = dictData.getMaxUsedId()+1;
            }
            
            /*Load heiarchy's levels*/
            String level = "level";
            int level_count = 1;
            Double strId= -1.0;
            
            while(obj.containsKey(level+level_count)){
                JSONObject levelValues = (JSONObject) obj.get(level+level_count);
                for(Object node : levelValues.keySet()){
                    String tkn = node.toString();
                    
                    if(dictData.containsString(tkn)){
                        strId = dictData.getStringToId(tkn).doubleValue();

                        dict.putIdToString(strId.intValue(), tkn);
                        dict.putStringToId(tkn, strId.intValue());
                    }
                    else{

                        if(!dict.containsString(tkn)){
                            if(tkn.equals("NaN")){
                                dict.putIdToString(2147483646, tkn);
                                dict.putStringToId(tkn,2147483646);
                            }
                            else{
                                dict.putIdToString(strCount, tkn);
                                dict.putStringToId(tkn, strCount++);
                            }

                        }
                        strId = dict.getStringToId(tkn).doubleValue();
                    }
                    this.stats.put(strId, new NodeStats(level_count-1));
                    
                    JSONArray children = (JSONArray) levelValues.get(node);
                    List<Double> ch = new ArrayList<>();
                    Double parent = strId.doubleValue();
                    
                    if(level_count - 1 == 0){
                        root = parent.doubleValue();
                        counterNodes ++;
                    }
                    
                    if(children!=null){
                        for(Object child : children){
                            String tknch = child.toString();
                            if(dictData.containsString(tknch)){
                                strId = dictData.getStringToId(tknch).doubleValue();

                                dict.putIdToString(strId.intValue(), tknch);
                                dict.putStringToId(tknch, strId.intValue());
                            }
                            else{

                                if(!dict.containsString(tknch)){
                                    if(tknch.equals("NaN")){
                                        dict.putIdToString(2147483646, tknch);
                                        dict.putStringToId(tknch,2147483646);
                                    }
                                    else{
                                        dict.putIdToString(strCount, tknch);
                                        dict.putStringToId(tknch, strCount++);
                                    }

                                }
                                strId = dict.getStringToId(tknch).doubleValue();
                            }
                            
                            this.stats.put(strId, new NodeStats(level_count));

                            counterNodes ++;
                            this.parents.put(strId, parent);
                            ch.add(strId);
                        }
                        
                    }
                    this.children.put(parent,ch);
                }
                level_count++;
                    
            }
            findAllParents();
        } catch (IOException ex) {
            amnesia.config.DebugOutput.exception(ex);
        } catch (org.json.simple.parser.ParseException ex) {
            amnesia.config.DebugOutput.exception(ex);
        }
    }
    
    @Override
    public void load() throws LimitException{
        try {
            br = new BufferedReader(new InputStreamReader(new FileInputStream(this.inputFile),StandardCharsets.UTF_8));
            processingMetadata();
            loadHierarchy();
            findAllParents();
            br.close();
        } catch (FileNotFoundException ex) {
            amnesia.config.DebugOutput.exception(ex);
        } catch (IOException ex) {
            amnesia.config.DebugOutput.exception(ex);
        }
        //amnesia.config.DebugOutput.println(" i am here");
        findAllParents();
    }
    
    public static DictionaryString getWholeDictionary(){
        return dict;
    }
    
    public static void setWholeDictionary(DictionaryString d){
        dict = d;
    }
    
    private void loadHierarchy() throws IOException, LimitException{
        String line;
        int curLevel = this.height - 1;
        int strCount;
        if(dictData.isEmpty() && dict.isEmpty()){
            amnesia.config.DebugOutput.println("Both empty");
            strCount = 1;
        }
        else if(!dictData.isEmpty() && !dict.isEmpty()){
            amnesia.config.DebugOutput.println("Both have values");
            if(dictData.getMaxUsedId() > dict.getMaxUsedId()){
                strCount = dictData.getMaxUsedId()+1;
            }
            else{
                strCount = dict.getMaxUsedId()+1;
            }
        }
        else if(dictData.isEmpty()){
            amnesia.config.DebugOutput.println("Dict data empty");
            strCount = dict.getMaxUsedId()+1;
        }
        else{
            amnesia.config.DebugOutput.println("Dict hier empty");
            strCount = dictData.getMaxUsedId()+1;
        }
//        int strCount = dictData.getMaxUsedId()+1;
        amnesia.config.DebugOutput.println("strCount starts: "+strCount);
        List<String> lastParents = new ArrayList<String>();
        Map<String,List<Double>> childrenLast = new HashMap<String,List<Double>>();
        List<Double> lastLevelChilds;
        Double strId= -1.0;

        
        while ((line = br.readLine()) != null) {
            String tokens[] = line.split(" ");
            if(line.trim().isEmpty()){
//                amnesia.config.DebugOutput.println("Line "+line);
                if(curLevel==this.height -1 ){
                    for(String tkn : lastParents){
                        
                        
                        if(dictData.containsString(tkn)){
                            strId = dictData.getStringToId(tkn).doubleValue();
                            
                            dict.putIdToString(strId.intValue(), tkn);
                            dict.putStringToId(tkn, strId.intValue());
                        }
                        else{
                           
                            if(!dict.containsString(tkn)){
                                if(tkn.equals("NaN")){
                                    dict.putIdToString(2147483646, tkn);
                                    dict.putStringToId(tkn,2147483646);
                                }
                                else{
                                    dict.putIdToString(strCount, tkn);
                                    dict.putStringToId(tkn, strCount++);
                                }
                                
                            }
                            strId = dict.getStringToId(tkn).doubleValue();
                        }
                        
                        this.stats.put(strId, new NodeStats(curLevel-1));
                        lastLevelChilds = childrenLast.get(tkn);
                        this.children.put(strId, lastLevelChilds);
                        
                        counterNodes += lastLevelChilds.size();
                        
                        for(Double chId : lastLevelChilds){
                            this.parents.put(chId, strId);
                            this.stats.put(chId, new NodeStats(curLevel));

                        }
                        
                        if(curLevel - 1 == 0 && lastParents.size()==1){
                            root = strId;
                            
                        }
                        
                    }
                }
                
                curLevel--;
                continue;
            }
            boolean isChild = false;
            List<Double> ch = new ArrayList<>();
            double idParent=-1;
            for (String token : tokens){
                if(token.equals("has")){
                    isChild = true;
//                    idParent = strId;
                    continue;
                }
                if(curLevel!= this.height-1){
                    
                    
                    
                    
                    if(dictData.containsString(token)){
                        strId = dictData.getStringToId(token).doubleValue();
                        
                        dict.putIdToString(strId.intValue(), token);
                        dict.putStringToId(token, strId.intValue());
                    }
                    else{
                        if(!dict.containsString(token)){
                            if(token.equals("NaN")){
                                dict.putIdToString(2147483646, token);
                                dict.putStringToId(token,2147483646);
                            }
                            else{
                                dict.putIdToString(strCount, token);
                                dict.putStringToId(token, strCount++);
                            }
                        }
                        strId = dict.getStringToId(token).doubleValue();
                    }
                    if(!isChild){
                        idParent = strId;
                    }
                    
                    if(isChild){
                        //amnesia.config.DebugOutput.println(token);
                        ch.add(strId);
                        counterNodes ++;
                        this.stats.put(strId, new NodeStats(curLevel));
                        this.parents.put(strId, idParent);
//                        if(!this.children.containsKey(strId) && !this.dictData.containsString(token) && !this.dictData.containsId((int)strId)){
//                            this.dict.putIdToString((int)strId, token);
//                            dict.putStringToId(token, (int)strId);
//                        }
                    }
                    else{
                        this.stats.put(strId, new NodeStats(curLevel-1));

                        //level 0 and isChild == false then set as root
                        if(curLevel - 1 == 0){
                            root = idParent;
                            this.stats.put(root, new NodeStats(0));
                            counterNodes ++;
                        }
                    }
                }
                else{
                    if(isChild && !dictData.containsString(token) && !dict.containsString(token)){
                        
                        if(token.equals("NaN")){
                            dict.putIdToString(2147483646, token);
                            dict.putStringToId(token,2147483646);
                            ch.add(2147483646.0);
                        }
                        else{
                            dict.putIdToString(strCount, token);
                            dict.putStringToId(token, strCount++);
                            ch.add((double)strCount-1);
                        }
                        
                    }
                    else if(isChild){
                        if(dictData.containsString(token)){
                            strId = dictData.getStringToId(token).doubleValue();
                            dict.putIdToString(strId.intValue(), token);
                            dict.putStringToId(token, strId.intValue());
                        }
                        else {
                            strId = dict.getStringToId(token).doubleValue();
                        }
                        
                        ch.add(strId);
                    }
                    else if(token.equals(tokens[0])){
                       lastParents.add(token);
                    }
                    
                }
                
                
                
                
            }
            
            if(curLevel != this.height -1){
                this.children.put(idParent, ch);
            }
            else{
                childrenLast.put(tokens[0], ch);
            }

        }
        

        amnesia.config.DebugOutput.println("Num Nodes "+this.counterNodes);
        
    }
    
    private void processingMetadata() throws IOException{
        
        String line;
        while ((line = br.readLine()) != null) {
            //amnesia.config.DebugOutput.println(line);
            if(line.trim().isEmpty())
                break;
            
            //amnesia.config.DebugOutput.println("Metadata: " + line);
            String[] tokens = line.split(" ");
            if(tokens[0].equalsIgnoreCase("name")){
                this.name = tokens[1];
            }
            else if(tokens[0].equalsIgnoreCase("type")){
                this.nodesType = tokens[1];
            }
            else if(tokens[0].equalsIgnoreCase("height")){
                this.height = Integer.parseInt(tokens[1]);
            }
        }
    }
    
    
    @Override
    public void findAllParents(){
        List<Double> tempChild = null;
        int i = 0;
        int level = 0;
        ArrayList<Double> tempArr1 = new ArrayList<>();
        ArrayList<Double> tempArr2 = new ArrayList<>();
        
        tempArr1.add(root);
        allParents.put(level, tempArr1);
        tempArr2 = (ArrayList<Double>) tempArr1.clone();
        level ++;
        
        while (level <= height - 1 ){
            tempArr1 = new ArrayList<>();
            for (Double x : tempArr2) {
                tempChild = children.get(x);
                if ( tempChild != null){
                    for ( i = 0 ; i < tempChild.size() ; i ++ ){
                        tempArr1.add(tempChild.get(i));
                    }
                }
            }
            allParents.put(level, tempArr1);
            tempArr2 = (ArrayList<Double>) tempArr1.clone();
            level ++;
        }
    }
    
    
    @Override
    public List<Double> getChildren(Double parent){
        return this.children.get(parent);
    }
    
    
    @Override
    public Integer getLevel(Double node){
        NodeStats nodeStats = this.stats.get(node);
        if(nodeStats == null){
//            amnesia.config.DebugOutput.println("Error: stats for node " + node + "value dictionary data "+dictData.getIdToString(node.intValue())+" value dictionary hierarvhy "+dict.getIdToString(node.intValue())+ " cannot be found!");
            return null;
        }
        
        return nodeStats.getLevel();
    }
    
    @Override
    public boolean checkExistance(Double d){
        if(d.doubleValue() != root.doubleValue()){
            return this.parents.get(d) != null;
        }
        else{
            return true;
        }
    }
    
    @Override
    public Double getParent(Double node, int ti) {
        if(levelpFlash.get(ti) == null){
            return this.parents.get(node);
        }
        else{
            Double anonValue = this.parents.get(node);
            if(this.getLevel((double)node) == null){
                return null;
            }
            if(levelpFlash.get(ti) == this.getLevel((double)node)){
                return anonValue;
            }
            else{
                return node;
            }
        }
    }
    
    
    
    @Override
    public Double getParent(Double node){
        /*amnesia.config.DebugOutput.println("Parentssssssss");
        for (Map.Entry<Double, Double> entry : parents.entrySet()) {
            amnesia.config.DebugOutput.println(entry.getKey()+" : "+entry.getValue());
        }
        amnesia.config.DebugOutput.println("childrens");
        for (Map.Entry<Double, List<Double>> entry : children.entrySet()) {
            amnesia.config.DebugOutput.println(entry.getKey()+" : "+entry.getValue());
        }
        
        
        amnesia.config.DebugOutput.println("i am here!!!");*/
        if(levelFlash == -1){
            return this.parents.get(node);
        }
        else{
            Double anonValue = this.parents.get(node);
//            amnesia.config.DebugOutput.println("Flash level "+levelFlash+" node "+node+" "+this.dictData.getIdToString(node.intValue()));
//            amnesia.config.DebugOutput.println("Flash level "+levelFlash+"  anon node "+anonValue+" anonNode "/*+this.dictData.getIdToString(anonValue.intValue())+" level node "+this.getLevel((double)node)*/);
//            amnesia.config.DebugOutput.println("Flash level "+levelFlash+" level anon node "+this.getLevel((double)anonValue)+" anonNode "+this.dict.getIdToString(anonValue.intValue())+" level node "+this.getLevel((double)node));
            if(this.getLevel((double)node) == null){
                return null;
            }
            if(levelFlash == this.getLevel((double)node)){
                return anonValue;
            }
            else{
                return node;
            }
        }
    }
    
    
//    @Override
//    public List<String> getSiblings(String node) {
//        return this.siblings.get(node);
//    }
    
    
    public int[][] getHierarchy() {
        throw new UnsupportedOperationException("Not supported yet."); //To change body of generated methods, choose Tools | Templates.
    }
    
    
    public void setHierarchy() {
        throw new UnsupportedOperationException("Not supported yet."); //To change body of generated methods, choose Tools | Templates.
    }
    
    
    public void print() {
        throw new UnsupportedOperationException("Not supported yet."); //To change body of generated methods, choose Tools | Templates.
    }
    
    
    public int getHierarchyLength() {
        throw new UnsupportedOperationException("Not supported yet."); //To change body of generated methods, choose Tools | Templates.
    }
    
    
    @Override
    public Double getRoot(){
        return root;
    }
    
    @Override
    public String getName(){
        return this.name;
    }
    
    
    @Override
    public Map<Integer, ArrayList<Double>> getAllParents() {
        return allParents;
    }
    
    @Override
    public void exportJson(String file) {
        JSONObject exported_hier = new JSONObject();
        exported_hier.put("hierType", "distinct");
        exported_hier.put("name",this.name);
        exported_hier.put("type", this.nodesType);
        exported_hier.put("height", this.height);
        
        String level_label = "level";
        int level_count = 1;
        
        while(this.allParents.containsKey(level_count-1) && level_count < this.height){
            List<Double> parents = this.allParents.get(level_count-1);
            JSONObject jsonParents = new JSONObject();
            
            for(Double curParent : parents){
                JSONArray children = new JSONArray();
                List<Double> childs = this.getChildren(curParent);
                if(childs != null && !childs.isEmpty()){
                    for(Double child : childs){
                        String childToken = dictData.getIdToString(child.intValue());
                        if(childToken == null){
                            childToken = dict.getIdToString(child.intValue());
                        }
                        children.add(childToken);
                    }
                    String parentVal = dict.getIdToString(curParent.intValue());
                    if(parentVal == null){
                        parentVal = dictData.getIdToString(curParent.intValue());
                    }
                    jsonParents.put(parentVal, children);
                }
            }
            exported_hier.put(level_label+level_count,jsonParents);
            level_count++;
        }
        
        try (PrintWriter out = new PrintWriter(new FileWriter(file))) {
            out.write(exported_hier.toString());
            out.flush();
            out.close();
        } catch (Exception e) {
            amnesia.config.DebugOutput.exception(e);
        }
    }
    
    
    public void export(String file) {
        try (PrintWriter writer = new PrintWriter(file, "UTF-8")) {
            writer.println("distinct");
            writer.println("name " + this.name);
            writer.println("type " + this.nodesType);
            writer.println("height " + this.height);
            writer.println();
            int counter = 1;
            
            //write parents - childen to file
            for(int curLevel = height - 2; curLevel >= 0; curLevel--){
                //amnesia.config.DebugOutput.println("i = " + curLevel + "\t children = " + this.allParents.get(curLevel).toString() );
                //List<String> p = this.allParents.get(curLevel);
                for (Double curParent : this.allParents.get(curLevel)){
                    if(this.getChildren(curParent) == null){
                        continue;
                    }
                    if(this.getChildren(curParent).isEmpty())
                        continue;
                    StringBuilder sb = new StringBuilder();
                    for (Double child : this.getChildren(curParent)){
                        String childToken;
                        if(curLevel == height-2){
                            childToken = dictData.getIdToString(child.intValue());
                            if(childToken == null){
                                childToken = dict.getIdToString(child.intValue());
                            }
                        }
                        else{
                            childToken = dict.getIdToString(child.intValue());
                            if(childToken == null){
                                childToken = dictData.getIdToString(child.intValue());
                            }
                        }
                        
                        sb.append(childToken);
                        sb.append(" ");
                    }
                    
                    String parentVal = dict.getIdToString(curParent.intValue());
                    if(parentVal == null){
                        parentVal = dictData.getIdToString(curParent.intValue());
                    }
                    writer.println(parentVal + " has " + sb.toString());
                }
                
                counter ++;
                writer.println();
                
            }
            writer.close();
        } catch (FileNotFoundException | UnsupportedEncodingException ex) {
            amnesia.config.DebugOutput.exception(ex);
        }
    }
    
    
    @Override
    public String getNodesType() {
        return nodesType;
    }
    
    
    @Override
    public void add(Double newObj, Double parent) throws LimitException {
        amnesia.config.DebugOutput.println("add () newItem: "  + newObj.toString() + " parentItem: " + parent.toString());
        
        
        counterNodes ++;
        
        if(parent != null){
            this.stats.put(newObj, new NodeStats(this.stats.get(parent).getLevel()+1));
            
            
            /* amnesia.config.DebugOutput.println("before");
            for (Map.Entry<Double, Double> entry : parents.entrySet()) {
            amnesia.config.DebugOutput.println(entry.getKey()+" : "+entry.getValue());
            }*/
            
            this.parents.put(newObj, parent);
            
            /*amnesia.config.DebugOutput.println("after");
            for (Map.Entry<Double, Double> entry : parents.entrySet()) {
            amnesia.config.DebugOutput.println(entry.getKey()+" : "+entry.getValue());
            }*/
            
            
            //add siblings
//            List<Double> cList = this.children.get(parent);
//            List<Double> sibs = new ArrayList<>();
//            if(cList != null)
//                sibs.addAll(cList);
//            this.siblings.put(newObj, sibs);
//            for(Double sib : sibs){
//                this.siblings.get(sib).add(newObj);
//            }
            
            
            /*amnesia.config.DebugOutput.println("before");
            for (Map.Entry<Double, List<Double>> entry : children.entrySet()) {
            amnesia.config.DebugOutput.println(entry.getKey()+" : "+entry.getValue());
            }*/
            
            this.children.put(newObj, new ArrayList<Double>());
            if(this.children.get(parent) != null){
                this.children.get(parent).add(newObj);
            }else{
                ArrayList<Double> c = new ArrayList<>();
                c.add(newObj);
                this.children.put(parent, c);
            }
            
            /*amnesia.config.DebugOutput.println("after");
            for (Map.Entry<Double, List<Double>> entry : children.entrySet()) {
            amnesia.config.DebugOutput.println(entry.getKey()+" : "+entry.getValue());
            }*/
            
            
            //amnesia.config.DebugOutput.println(height + " " + this.levels.get(parent));
            
            
            //parent is a leaf node
            
            
            if (this.stats.get(parent).getLevel() == allParents.size() - 1){
                ArrayList<Double> p = new ArrayList<>();
                p.add(newObj);
                this.allParents.put(this.stats.get(parent).getLevel() + 1, p);
                this.height++;
                
            }
            else{
                ArrayList<Double> childList = allParents.get(this.stats.get(parent).getLevel() + 1);
                childList.add(newObj);
                allParents.put(this.stats.get(parent).getLevel() + 1, childList);
                
            }
            
            /*amnesia.config.DebugOutput.println("after");
            for (Map.Entry<Integer, ArrayList<Double>> entry : allParents.entrySet()) {
            amnesia.config.DebugOutput.println(entry.getKey()+" : "+entry.getValue());
            }*/
            
        }
        else{
            amnesia.config.DebugOutput.println("Error: parent is null!");
        }
    }
    
    private boolean isLeafLevel(ArrayList<Double> parentsInLevel){
        boolean  leafLevel = true;
        
        for (Double parent : parentsInLevel){
            List<Double> ch = this.children.get(parent);
            if(ch != null && ch.size() > 0){
                leafLevel = true;
                break;
            }
        }
        return leafLevel;
    }
    
    @Override
    public Map<Integer, Set<Double>> remove(Double item)
    {
        Map<Integer, Set<Double>> nodesMap = BFS(item,null);
        for(Integer i = nodesMap.keySet().size() ; i > 0 ; i--)
        {
            //amnesia.config.DebugOutput.println(i + "-> " + nodesMap.get((i)));
            
            for(Double itemToDelete : nodesMap.get(i)){
                
//                if(this.getLevel(itemToDelete)!=this.height-1){
//                    dict.remove(itemToDelete.intValue());
//                }
                //amnesia.config.DebugOutput.println(itemToDelete.toString());
                if(itemToDelete.equals(root)){
                    amnesia.config.DebugOutput.println("Cannot remove root");
                    return null;
                }
                
                this.counterNodes--;
                children.remove(itemToDelete);
                children.get(this.parents.get(itemToDelete)).remove(itemToDelete);
                parents.remove(itemToDelete);
//                List<String> sibs = siblings.get(itemToDelete);
//                if(sibs != null){
//                    for(String sib : sibs){
//                        if(siblings.get(sib) != null)
//                            siblings.get(sib).remove(itemToDelete);
//                    }
//                }
//                siblings.remove(itemToDelete);
                List<Double> p = allParents.get(stats.get(itemToDelete).level);
                p.remove(itemToDelete);
                if(p.isEmpty()){
                    allParents.remove(stats.get(itemToDelete).level);
                    height--;
                }
                stats.remove(itemToDelete);
            }
            
            
        }
        return nodesMap;
    }
    
    
    
    
    @Override
    public void clear() {
        //amnesia.config.DebugOutput.println("model clear");
        children = new HashMap<>();
        stats = new HashMap<>();
        parents = new HashMap<>();
//        siblings = new HashMap<>();
        allParents = new HashMap<>();
        children.put(root, new ArrayList<Double>());
        stats.put(root, new NodeStats(0));
        //amnesia.config.DebugOutput.println("model : " + root.toString());
        /*
        ArrayList<Object> tList = new ArrayList<>();
        tList.add(root);
        allParents.put(0, tList);
        */
        height = 1;
    }
    
    
    
    @Override
    public void edit(Double oldValue, Double newValue){
        //update children map
        Double parent = null;
        ArrayList parentsList = null;
        List<Double> childrenListNew = null;
        boolean changeRoot = false;
        
        /*amnesia.config.DebugOutput.println(this.stats.get(oldValue).getLevel());
        amnesia.config.DebugOutput.println("before");
        for (Map.Entry<Double, List<Double>> entry : this.children.entrySet()) {
        amnesia.config.DebugOutput.println(entry.getKey()+" : "+entry.getValue());
        }*/
        
        List<Double> childrenList = this.children.get(oldValue);
        if(childrenList != null){//node
            if ( allParents.get(0).get(0).equals(oldValue)){
                //amnesia.config.DebugOutput.println("root");
                
                //children
                this.children.put(newValue, childrenList);
                this.children.remove(oldValue);
                
                changeRoot = true;
                
                //parents
                for ( int i = 0; i < childrenList.size() ; i ++ ){
                    this.parents.remove(childrenList.get(i));
                    this.parents.put(childrenList.get(i), newValue);
                }
                
                //allParents
                parentsList = allParents.get(0);
                parentsList.remove(0);
                parentsList.add(newValue);
                allParents.put(0,parentsList);
                this.stats.remove(root);
                this.root = newValue;
                this.stats.put(root, new NodeStats(0));
            }
            else{
                // amnesia.config.DebugOutput.println("node");
                
                //children structure
                //its children
                this.children.put(newValue, childrenList);
                this.children.remove(oldValue);
                
                //his father children
                parent = this.parents.get(oldValue);
                childrenListNew = this.children.get(parent);
                for ( int i = 0 ; i < childrenListNew.size() ; i ++ ){
                    if ( childrenListNew.get(i).equals(oldValue)){
                        childrenListNew.remove(i);
                        childrenListNew.add(newValue);
                        this.children.put(parent, childrenListNew);
                        break;
                    }
                }
                
                //parent structure
                //its parent
                this.parents.put(newValue, parent);
                this.parents.remove(oldValue);
                
                //its children's father
                for ( int i = 0; i < childrenList.size() ; i ++ ){
                    this.parents.remove(childrenList.get(i));
                    this.parents.put(childrenList.get(i), newValue);
                }
                
                //allParents
                parentsList = allParents.get(this.stats.get(oldValue).getLevel());
                for ( int i = 0 ; i < parentsList.size() ; i ++ ) {
                    if (parentsList.get(i).equals(oldValue)){
                        parentsList.remove(i);
                        parentsList.add(newValue);
                        allParents.put(this.stats.get(oldValue).getLevel(), parentsList);
                        break;
                    }
                }
                
            }
            
        }
        else{//leaf
            
            //children
            parent = this.parents.get(oldValue);
            childrenListNew = this.children.get(parent);
            for ( int i = 0 ; i < childrenListNew.size() ; i++ ){
                if ( childrenListNew.get(i).equals(oldValue)){
                    childrenListNew.remove(i);
                    childrenListNew.add(newValue);
                    this.children.put(parent, childrenListNew);
                    break;
                }
            }
            
            //parents
            this.parents.put(newValue,parent);
            this.parents.remove(oldValue);
            
            
            //allParents
            parentsList = allParents.get(allParents.size()-1);
            for( int i = 0 ; i < parentsList.size() ; i ++ ){
                if (parentsList.get(i).equals(oldValue)){
                    parentsList.remove(i);
                    parentsList.add(newValue);
                    allParents.put(allParents.size()-1, parentsList);
                    break;
                }
            }
            
        }
        
        if(!changeRoot){
            this.stats.put(newValue, this.stats.get(oldValue));
            this.stats.remove(oldValue);
        }
        
        /*amnesia.config.DebugOutput.println("after");
        for (Map.Entry<Double, List<Double>> entry : this.children.entrySet()) {
        amnesia.config.DebugOutput.println(entry.getKey()+" : "+entry.getValue());
        }
        
        amnesia.config.DebugOutput.println("after");
        for (Map.Entry<Double, Double> entry : this.parents.entrySet()) {
        amnesia.config.DebugOutput.println(entry.getKey()+" : "+entry.getValue());
        }
        amnesia.config.DebugOutput.println("after");
        for (Map.Entry<Integer, ArrayList<Double>> entry : this.allParents.entrySet()) {
        amnesia.config.DebugOutput.println(entry.getKey()+" : "+entry.getValue());
        }
        amnesia.config.DebugOutput.println("after");
        for (Map.Entry<Double, NodeStats> entry : this.stats.entrySet()) {
        amnesia.config.DebugOutput.println(entry.getKey()+" : "+entry.getValue());
        }*/
        
        /*
        if(parent != null){
        int index = this.children.get(this.getParent(oldValue)).indexOf(oldValue);
        this.children.get(this.getParent(oldValue)).set(index, newValue);
        
        //update parents map
        Double parent = this.parents.get(oldValue);
        
        this.parents.remove(oldValue);
        this.parents.put(newValue, parent);
        
        
        }
        
        if(childrenList != null){
        for(Double child : childrenList){
        this.parents.put(child, newValue);
        }
        }
        
        //        if(this.getSiblings(oldValue) != null){
        //            List<Double> mySiblings = this.siblings.get(oldValue);
        //            this.siblings.remove(oldValue);
        //            this.siblings.put(newValue, mySiblings);
        //            for (Double sib : mySiblings){
        //                amnesia.config.DebugOutput.println("sibling : " + sib);
        //                int i = this.siblings.get(sib).indexOf(oldValue);
        //                amnesia.config.DebugOutput.println(i);
        //                if(i != -1){        //TODO: fix this!
        //                    this.siblings.get(sib).set(i, newValue);
        //                }
        //
        //            }
        //        }
        
        //update allParents
        ArrayList<Double> parentsInLevel = this.allParents.get(this.stats.get(oldValue).getLevel());
        
        if(parentsInLevel != null){
        int i = parentsInLevel.indexOf(oldValue);
        if(i != -1){         //parent not found
        amnesia.config.DebugOutput.println("to i : " + i + " oldvalue : " + oldValue.toString());
        parentsInLevel.set(i, newValue);
        }
        }
        
        //update levels
        this.stats.put(newValue, this.stats.get(oldValue));
        this.stats.remove(oldValue);
        */
    }
    
    
    @Override
    public boolean contains(Double o){
        return stats.get(o) != null;
    }
    
    
    @Override
    public Map<Integer,Set<Double>> dragAndDrop(Double firstObj, Double lastObj) {
        Double parentFirstObj ;
        ArrayList childs1 = null;
        ArrayList childs2 = null;
        ArrayList simb1 = null;
        ArrayList simb2 = null;
        ArrayList parents = null;
        int levelFirstObj;
        int levelLastObj;
        int levelObj;
        int newLevel;
        Set<Double> s = null;
        NodeStats nodeStat = null;
        
        
        
        //amnesia.config.DebugOutput.println("Drag and Dropppppppp");
        
        /*amnesia.config.DebugOutput.println("before");
        for (Map.Entry<String, NodeStats> entry : this.stats.entrySet()) {
        amnesia.config.DebugOutput.println(entry.getKey()+" : "+entry.getValue().level +":"+entry.getValue().weight);
        } */
        
        /*amnesia.config.DebugOutput.println("before");
        for (Map.Entry<Double, List<Double>> entry : this.children.entrySet()) {
        amnesia.config.DebugOutput.println(entry.getKey()+" : "+entry.getValue());
        List <Double> d = entry.getValue();
        for( int i = 0 ; i < d.size() ; i ++  ){
        amnesia.config.DebugOutput.println(d.get(i) + "level:" + this.getLevel(d.get(i)) );
        }
        }*/
        
        //amnesia.config.DebugOutput.println("old height = " + this.height);
        
        Map<Integer,Set<Double>> m = this.BFS(firstObj,lastObj);
        
        if ( m != null ){
            
            //afairw to prwto komvo apo ta paidia(children) tou patera tou
            parentFirstObj = this.getParent(firstObj);
            childs1 = (ArrayList) this.getChildren(parentFirstObj);
            for( int i = 0 ; i < childs1.size() ; i ++ ){
                if ( childs1.get(i).equals(firstObj)){
                    childs1.remove(i);
                    break;
                }
            }
            
            
            //allazw ton parent tou prwtou paidiou
            this.parents.put(firstObj,lastObj);
            
            
            //afairw ta siblings tou prwtou komvou
//            this.siblings.remove(firstObj);
            
            
            //topothetw to prwto komvo sta swsta siblings
//            childs1 = (ArrayList) this.getChildren(lastObj);
//            simb1 = null;
//            if (childs1 != null ){
//                simb1 = new ArrayList<Double>();
//                for ( int i = 0 ; i < childs1.size() ; i++ ){
//                    simb1.add(childs1.get(i));
//                    simb2 = (ArrayList)this.getSiblings((Double) childs1.get(i));
//                    if ( simb2 != null){
//                        simb2.add(firstObj);
//                    }
//                    else{
//                        simb2 = new ArrayList<Double>();
//                    }
//                }
//            }
//            this.siblings.put(firstObj, simb1);
            
            
            //vazw ton prwto komvo sta paidia(children) tou deuterou komvou
            if ( this.getChildren(lastObj) != null ){
                this.getChildren(lastObj).add(firstObj);
            }
            else{
                childs1 = new ArrayList<Double>();
                childs1.add(firstObj);
                this.children.put(lastObj, childs1);
            }
            
            
            //diagrafw to allparents tou prwtou kai tou dentrou tou
            for ( int i = 1 ; i <= m.size() ; i ++ ){
                s = m.get(i);
                for( Double node : s ){
                    //amnesia.config.DebugOutput.println("node = " + node );
                    levelObj = this.getLevel(node);
                    parents = this.allParents.get(levelObj);
                    // amnesia.config.DebugOutput.println("level = " + levelObj);
                    for( int j = 0 ; j < parents.size() ; j++ ){
                        if ( parents.get(j).equals(node)){
                            parents.remove(j);
                        }
                    }
                }
            }
            
            //topothetw ton prwto komvo kai to dentro tou sto allparents
            levelLastObj = this.getLevel(lastObj);
            
            //simb2 = this.allParents.get(levelLastObj);
            //simb2.add(lastObj);
            newLevel = levelLastObj;
            for ( int i = 1 ; i <= m.size() ; i ++ ){
                s = m.get(i);
                newLevel = newLevel + 1;
                if ( newLevel > this.allParents.size() - 1){// giati to allParents arxizei apo to miden
                    parents = new ArrayList<Double>();
                    parents.addAll(s);
                    this.allParents.put(newLevel,parents);
                    parents = null;
                }
                else{
                    parents = this.allParents.get(newLevel);
                    parents.addAll(s);
                    parents = null;
                }
            }
            
            
            
            //allazw ta level tou dentrou tou prwtou komvou
            levelFirstObj =  this.getLevel(firstObj);
            levelLastObj = this.getLevel(lastObj);
            newLevel = levelLastObj + 1;
            nodeStat = this.stats.get(firstObj);
            nodeStat.level = newLevel;
            
            for ( int i = 2 ; i <= m.size() ; i ++  ){
                newLevel = newLevel + 1;
                s = m.get(i);
                for (Double d : s){
                    nodeStat = this.stats.get(d);
                    nodeStat.level = newLevel;
                }
            }
            
            //height
            this.height = allParents.size();
            //amnesia.config.DebugOutput.println("new height = " + this.height);
            
        }
        
        /* amnesia.config.DebugOutput.println("after");
        for (Map.Entry<String, NodeStats> entry : this.stats.entrySet()) {
        amnesia.config.DebugOutput.println(entry.getKey()+" : "+entry.getValue().level +":"+entry.getValue().weight);
        }*/
        
        
        /*amnesia.config.DebugOutput.println("after");
        for (Map.Entry<Double, List<Double>> entry : this.children.entrySet()) {
        amnesia.config.DebugOutput.println(entry.getKey()+" : "+entry.getValue().toString());
        List <Double> d = entry.getValue();
        for( int i = 0 ; i < d.size() ; i ++  ){
        amnesia.config.DebugOutput.println(d.get(i) + "level:" + this.getLevel(d.get(i)) );
        }
        }*/
        
        return m;
    }
    
    
    @Override
    public Integer getHeight() {
        return this.height;
    }
    
    
    public Map<Integer,Set<Double>> BFS(Double firstnode,Double lastNode){
        Map<Integer,Set<Double>> bfsMap = new HashMap<>();
        LinkedList<Double> listNodes = new LinkedList<Double>();
        ArrayList childs1 = null;
        int counter = 1;
        int levelNode1;
        int levelNode2;
        Set s = new HashSet<Double>();
        
        
        s.add(firstnode);
        bfsMap.put(counter,s);
        listNodes.add(firstnode);
        counter ++;
        levelNode1 = this.getLevel(firstnode);
        
        while (!listNodes.isEmpty()){
            childs1 = (ArrayList) this.getChildren(listNodes.getFirst());
            if ( childs1 != null && !childs1.isEmpty()){// ean exei paidia
                levelNode2 = this.getLevel((Double) childs1.get(0));
                amnesia.config.DebugOutput.println("edw lala " + levelNode2 + " " + childs1.get(0));
                if (levelNode2 == levelNode1){// ean einai sto idio epipedo tote valta sto proigoumeno set
                    s.addAll(childs1);
                    if ( lastNode != null){
                        if (s.contains(lastNode)){
                            bfsMap = null;
                            break;
                        }
                    }
                    bfsMap.put(counter, s);
                }
                else{// ean den einai sto idio epipedo dimiourgise kainourgio set
                    s = new HashSet<Double>();
                    levelNode1 = levelNode2;
                    s.addAll(childs1);
                    if ( lastNode != null ){
                        if (s.contains(lastNode)){
                            bfsMap = null;
                            break;
                        }
                    }
                    bfsMap.put(counter, s);
                    
                }
                listNodes.addAll(childs1);//add ola stin linked list
                
                if (listNodes.size() > 1){
                    if ( this.stats.get(listNodes.getFirst()).level != this.stats.get(listNodes.get(1)).level ){//ean to epomeno stoixeio tis listas exei allo level tote auksise ton counter
                        counter ++;
                    }
                }
                else{//ean uparxei mono ena stoixeio stin lista auksise ton counter
                    counter ++;
                }
            }
            
            listNodes.removeFirst();//remove to prwto stoixeio tis linkedlist giati to exoume tsekarei
        }
        
        
        return bfsMap;
        
    }
    
    
    @Override
    public void computeWeights(Data dataset, String column) {
        for(Double node : this.stats.keySet()){
            NodeStats s = this.stats.get(node);
            s.weight = 0;
        }
        
        //find index of column
        Integer c;
        double[][] data = dataset.getDataSet();
        for(c  = 0 ; c < dataset.getColNamesPosition().keySet().size() ; c++){
            if(dataset.getColNamesPosition().get(c).equals(column)){
                break;
            }
        }
        
//        DictionaryString dict = dataset.getDictionary();
        if(dict == null){
            amnesia.config.DebugOutput.println("No dictionary found  " );
            return;
        }
        //amnesia.config.DebugOutput.println(c);
        
        if(dataset instanceof SETData){
            for (double[] rowData : data) {
                for(double d : rowData){
//                    String fromDict = dict.getIdToString((int)d);
                    NodeStats s = this.stats.get(d);
                    
                    if(s != null){      //find weights of leaf level
                        List<Double> cList = this.children.get(d);
                        if(cList == null || cList.isEmpty()){
                            
                            //amnesia.config.DebugOutput.println(rowData[c]);
                            s.weight++;
                        }
                    }
                }
            }
        }
        else if(dataset instanceof RelSetData){
            RelSetData datasetRelSet = (RelSetData) dataset;
            if(c == datasetRelSet.getSetColumn() ){
                data = datasetRelSet.getSet();
                for (double[] rowData : data) {
//                    amnesia.config.DebugOutput.println("rowData "+Arrays.toString(rowData));
                    for(double d : rowData){
    //                    String fromDict = dict.getIdToString((int)d);
                        NodeStats s = this.stats.get(d);

                        if(s != null){      //find weights of leaf level
                            List<Double> cList = this.children.get(d);
                            if(cList == null || cList.isEmpty()){

                                //amnesia.config.DebugOutput.println(rowData[c]);
                                s.weight++;
                            }
                        }
                    }
                }
            }
            else{
                for (double[] columnData : data) {
//                String fromDict = dict.getIdToString((int)columnData[c]);
                    NodeStats s = this.stats.get(columnData[c]);

                    if(s != null){      //find weights of leaf level
                        List<Double> cList = this.children.get(columnData[c]);
                        if(cList == null || cList.isEmpty()){

                            //amnesia.config.DebugOutput.println(rowData[c]);
                            s.weight++;
                        }
                    }
                }  
            }
        }
        else{
            for (double[] columnData : data) {
//                String fromDict = dict.getIdToString((int)columnData[c]);
                NodeStats s = this.stats.get(columnData[c]);
                
                if(s != null){      //find weights of leaf level
                    List<Double> cList = this.children.get(columnData[c]);
                    if(cList == null || cList.isEmpty()){
                        
                        //amnesia.config.DebugOutput.println(rowData[c]);
                        s.weight++;
                    }
                }
            }
        }
        
        //find weights for inner nodes
        for(int j = this.allParents.keySet().size()-2 ; j>=0 ; j--){
            for(Double node : this.allParents.get(j)){
                Integer totalWeight = 0;
                List<Double> cList = this.children.get(node);
                if(cList != null && !cList.isEmpty()){
                    for(Double child : cList){
                        totalWeight += this.stats.get(child).weight;
                    }
                    this.stats.get(node).weight = totalWeight;
                }
                
            }
        }
    }
    
    @Override
    public Double checkColumn(int column, Data dataset){
        
//        DictionaryString colDict = dataset.getDictionary();
        
        double[][] data = dataset.getDataSet();
        int dataLength = dataset.getDataLenght();
        
        //check if every value in the column is present in this hierarchy
        for(int i=0; i<dataLength; i++){
            
            //if not, return value missing
            if(!this.stats.containsKey(dictData.getIdToString((int)data[i][column]))){
                return data[i][column];
            }
        }
        
        
        return null;
    }
    
    @Override
    public Integer getWeight(Double node){
        NodeStats stats = this.stats.get(node);
        if(stats == null){
            return null;
        }
        return stats.weight;
    }
    
    
    public void incWeight(Double node){
        this.stats.get(node).weight++;
    }
    
//    @Override
//    public void setHierachyType(String type) {
//        this.hierarchyType = type;
//    }
    
    @Override
    public String getHierarchyType() {
        return this.hierarchyType;
    }
    
    @Override
    public void autogenerate() throws LimitException {
        throw new UnsupportedOperationException("Not supported yet."); //To change body of generated methods, choose Tools | Templates.
    }
    
    @Override
    public boolean validCheck(String parsePoint) {
        throw new UnsupportedOperationException("Not supported yet."); //To change body of generated methods, choose Tools | Templates.
    }
    
    @Override
    public DictionaryString getDictionary() {
        return this.dict;
    }
    
    @Override
    public DictionaryString getDictionaryData(){
        return this.dictData;
    }
    
    @Override
    public void transformParents(){
        parentsInteger = null;
        parentsInteger = new HashMap<>();
        for (Double key : parents.keySet()) {
            parentsInteger.put(key.intValue(), parents.get(key).intValue());
        }
        
        
    }
    
    @Override
    public  Map<Integer,Integer> getParentsInteger(){
        return parentsInteger;
    }
    
//    @Override
//    public Double getParent(Double d) {
//        throw new UnsupportedOperationException("Not supported yet."); //To change body of generated methods, choose Tools | Templates.
//    }
    
    @Override
    public int getLevelSize(int level) {
        return this.allParents.get(this.height - level - 1).size();
    }
    
    @Override
    public double getParentId(double d) {
//        String stringValue = this.dict.getIdToString((int)d);
        Double parentStringValue = this.parents.get(d);
        if(parentStringValue == null){
            return -1;
        }
        else{
            return parentStringValue;
        }
    }
    
    @Override
    public void buildDictionary(DictionaryString dictionary) {
//        int id = dictionary.getMaxUsedId();
//        
//        //add values to dictionnary bottom-up
//        for(int curLevel = Collections.max(this.allParents.keySet()); curLevel != -1; curLevel--){
//            for(String value : this.allParents.get(curLevel)){
//                if(!dictionary.containsString(value)){
//                    dictionary.putIdToString(++id, value);
//                    dictionary.putStringToId(value, id);
//                }
//            }
//        }
//        
//        //set column's dictionary the same as hierarchy's
//        this.dict = dictionary;
    }

    @Override
    public Set<Double> getChildrenIds(double d) {
//        amnesia.config.DebugOutput.println(this.stats.keySet().size());
//        String stringValue = this.dict.getIdToString((int)d);
        List<Double> childrenIds = this.children.get(d);
        Set<Double> chs = null;
        
        if(childrenIds != null){
            chs = new HashSet<>(childrenIds);
//            amnesia.config.DebugOutput.println(childrenStrings);
//            for(String child : childrenStrings){
//                
//                chs.add((double)this.dict.getStringToId(child));
//            }
        }
        return chs;
    }

    @Override
    public Integer getLevel(double nodeId) {
//        amnesia.config.DebugOutput.println("getLevel hierarchy = " + nodeId + "\t height = " + this.height);
//        String value = this.dict.getIdToString((int)nodeId);
        if(this.getLevel((Double)nodeId) == null){
            return null;
        }
        return (this.height - this.getLevel((Double)nodeId) - 1) ;
    }

    @Override
    public List<Integer> getNodeIdsInLevel(int level) {
        /*int curLevel = this.height - level - 1;
        amnesia.config.DebugOutput.println("currentLevel = " + curLevel);
        List<Integer> curLevelIds = this.allParentIds.get(curLevel);
        if(curLevelIds == null){
            
            ArrayList<Double> nodesInLevel = this.getAllParents().get(curLevel);
            
            List<Integer> nodeIdsInLevel = new ArrayList<>(nodesInLevel.size());
            for(Double id : nodesInLevel){
                if ( curLevel == this.height - 1){
                    nodeIdsInLevel.add(id.intValue());
                    //nodeIdsInLevel.add(this.dictData.g);
                }
                else{
                    nodeIdsInLevel.add(id.intValue());
                }
            }
            
            this.allParentIds.put(curLevel, nodeIdsInLevel);
            return nodeIdsInLevel;
        }
        else{
            return curLevelIds;
        }*/
        
        int curLevel = this.height - level - 1;
//        amnesia.config.DebugOutput.println("currentLevel = " + curLevel);
        List<Integer> curLevelIds = this.allParentIds.get(curLevel);
        if(curLevelIds == null){
            
            ArrayList<Double> nodesInLevel = this.getAllParents().get(curLevel);          
            List<Integer> nodeIdsInLevel = new ArrayList<>(nodesInLevel.size());
            for(Double id : nodesInLevel){
                if ( curLevel == this.height - 1){
                    nodeIdsInLevel.add(id.intValue());
                    //nodeIdsInLevel.add(this.dictData.g);
                }
                else{
                    nodeIdsInLevel.add(id.intValue());
                }
            }
            
            this.allParentIds.put(curLevel, nodeIdsInLevel);
            return nodeIdsInLevel;
        }
        else{
            return curLevelIds;
        }
        
    }

    @Override
    public Integer getWeight(double nodeId) {
//        String value = this.dict.getIdToString((int)nodeId);
        return getWeight((Double)nodeId);
    }
    

    @Override
    public int findAllChildren(Double node,int sum, boolean onlyLeaves) {
        int result = 0;
       
        List<Double> child = this.getChildren(node);
       
        if ( child == null){
            return 1;
        }

        for (int i =0 ; i < child.size() ; i ++){
            if(onlyLeaves || node.equals(this.root)){
                result = findAllChildren(child.get(i),sum,onlyLeaves) + result;
            }
            else{
                result = findAllChildren(child.get(i),sum,onlyLeaves) + result + 1;
            }
        }

        return result;    
    }

    @Override
    public String getInputFile() {
        return inputFile;
    }

    @Override
     public Graph getGraph(String node, int nodeLevel) {
        Graph graph = new Graph();
        Node n = null;
        Edge e = null;
        ArrayList<String> nodes = null;
        boolean FLAG = false;
        String parent = null;
        List<Double> nodeChilds = null;
        int counter = 0;
        int counterNode = 0;
        String color = null;
        String label = null;
        Double nodeId;
        String nodeChild;
        
        amnesia.config.DebugOutput.println("roottttttttttttttttttttttttttt = " + root);
        amnesia.config.DebugOutput.println("nodeeeeeeeeeeeeeeeeeeeeee = " + node);
        
      
        
        if ( !node.equals("(null)") && !node.equals("") && nodeLevel != 0 ){
            
            if(dict.containsString(node)){
                nodeId = (double) dict.getStringToId(node);
            }
            else{
                nodeId = (double) dictData.getStringToId(node);
            }
            
            amnesia.config.DebugOutput.println("i am here"+nodeId);
            counter = 1;
            if (height > nodeLevel + 1){
                for (int i = nodeLevel ; i >= 0 ; i --){
                    nodeChilds = this.children.get(nodeId);
                    //amnesia.config.DebugOutput.println(node);
                    counterNode = counter;
                    counter ++;                
                    //Collections.sort(nodeChilds);
                    if ( nodeChilds != null){
                        Collections.sort(nodeChilds);
                        for (int j = 0 ; j < nodeChilds.size() ; j ++){
                            if (this.getLevel(nodeChilds.get(j)) == this.height -1){
                                color = "red";
                                nodeChild = dictData.getIdToString(nodeChilds.get(j).intValue());
                                if(nodeChild == null){
                                    nodeChild = dict.getIdToString(nodeChilds.get(j).intValue()); 
                                }
                            }
                            else{
                                color = null;
                                nodeChild = dict.getIdToString(nodeChilds.get(j).intValue());
                                if(nodeChild == null){
                                  nodeChild = dictData.getIdToString(nodeChilds.get(j).intValue());  
                                }
                            }
                            
                            if (nodeChild.equals("NaN")){
                                label = "(null)";
                            }
                            else{
                                label = nodeChild;
                            }

//                            n = new Node(nodeChilds.get(j),label,i+1,color,this.hierarchyType + "," +this.nodesType); 
                            
                            n = new Node(nodeChild,label,i+1,color,this.hierarchyType + "," +this.nodesType);
                            graph.setNode(n);
                            e = new Edge(node,nodeChild);
                            graph.setEdge(e);
                            counter ++;
                        }
                    }
                    else{
                        amnesia.config.DebugOutput.println("noChildren");
                    }
                    nodeId = this.parents.get(nodeId);
                    amnesia.config.DebugOutput.println("ParentId: "+nodeId);
                    if(nodeId!=null){
                        node = dict.getIdToString(nodeId.intValue());
                        if(node == null){
                            node = dictData.getIdToString(nodeId.intValue());
                        }
                    }
                    //amnesia.config.DebugOutput.println("node = " + node);
                }
                n = new Node(dict.getIdToString(root.intValue()),dict.getIdToString(root.intValue()),0,null,null);
                graph.setNode(n);
                Collections.reverse(graph.getNodeList());
                Collections.reverse(graph.getEdgeList());
                
            }
            else{
                amnesia.config.DebugOutput.println("i am here222");
                for (int i = nodeLevel ; i >= 0 ; i --){
                    nodeChilds = this.children.get(nodeId);
                   
                    amnesia.config.DebugOutput.println("ola kala");
                    //Collections.sort(nodeChilds);
                    if ( nodeChilds != null){
                        counterNode = counter;
                        counter ++;
                        Collections.sort(nodeChilds);
                        for (int j = 0 ; j < nodeChilds.size() ; j ++){
                            if (this.getLevel(nodeChilds.get(j)) == this.height -1){
                                color = "red";
                                nodeChild = dictData.getIdToString(nodeChilds.get(j).intValue());
                                if(nodeChild == null){
                                    nodeChild = dict.getIdToString(nodeChilds.get(j).intValue());
                                }
                            }
                            else{
                                color = null;
                                nodeChild = dict.getIdToString(nodeChilds.get(j).intValue());
                                if(nodeChild == null){
                                  nodeChild = dictData.getIdToString(nodeChilds.get(j).intValue());  
                                }
                            }
                            
                            if (nodeChild.equals("NaN")){
                                label = "(null)";
                            }
                            else{
                                label = nodeChild;
                            }
                            n = new Node(nodeChild,label,i+1,color,this.hierarchyType + "," +this.nodesType);  
                            graph.setNode(n);
                            amnesia.config.DebugOutput.println("Node "+node+" child "+nodeChild);
                            e = new Edge(node ,nodeChild);
                            graph.setEdge(e);
                            counter ++;
                        }
                    }
                    else{
                        amnesia.config.DebugOutput.println("noChildren");
                    }
                    nodeId = this.parents.get(nodeId);
                    if(nodeId!=null){
                        node = dict.getIdToString(nodeId.intValue());
                        if(node == null){
                            node = dictData.getIdToString(nodeId.intValue());
                        }
                    }
                    //amnesia.config.DebugOutput.println("node = " + node);
                }
                n = new Node(dict.getIdToString(root.intValue()),dict.getIdToString(root.intValue()),0,null,this.hierarchyType + "," +this.nodesType);
                graph.setNode(n);
            
            }
            
        }
        else{
            nodeId = root;
            nodeLevel= 0;
            for (int i = nodeLevel ; i >= 0 ; i --){
                    nodeChilds = this.children.get(nodeId);
                    //Collections.sort(nodeChilds);
                    counterNode = counter;
                    counter ++;
                    if ( nodeChilds != null){
                        Collections.sort(nodeChilds);
                        for (int j = 0 ; j < nodeChilds.size() ; j ++){

                            if (this.getLevel(nodeChilds.get(j)) == this.height -1){
                                color = "red";
                                nodeChild = dictData.getIdToString(nodeChilds.get(j).intValue());
                                if(nodeChild == null){
                                    nodeChild = dict.getIdToString(nodeChilds.get(j).intValue());
                                }
                            }
                            else{
                                color = null;
                                nodeChild = dict.getIdToString(nodeChilds.get(j).intValue());
                                if(nodeChild == null){
                                  nodeChild = dictData.getIdToString(nodeChilds.get(j).intValue());  
                                }
                            }
                            
                            if (nodeChild.equals("NaN")){
                                label = "(null)";
                            }
                            else{
                                label = nodeChild;
                            }
                            n = new Node(nodeChild,label,i+1,color,this.hierarchyType + "," +this.nodesType);  
                            graph.setNode(n);
                            e = new Edge(dict.getIdToString(root.intValue()),nodeChild);
                            graph.setEdge(e);
                            counter ++;
                        }
                    }
                    else{
                        amnesia.config.DebugOutput.println("noChildren");
                    }
                    nodeId = this.parents.get(nodeId);
                    
                    //amnesia.config.DebugOutput.println("nodeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeee = " + node);
                }
                amnesia.config.DebugOutput.println("Root "+root+" dictionary ");
                n = new Node(dict.getIdToString(root.intValue()),dict.getIdToString(root.intValue()),0,null,this.hierarchyType + "," +this.nodesType);
                graph.setNode(n);
            
            
        }
        
        //Collections.reverse(graph.getNodeList());
        //Collections.reverse(graph.getEdgeList());

        /*for ( int i = 0 ; i < graph.getNodeList().size() ; i ++){
            amnesia.config.DebugOutput.println(graph.getNodeList().get(i).getId() + "\t level = " + graph.getNodeList().get(i).getLevel() + "\tlabel = "+ graph.getNodeList().get(i).getLabel() );
        }
        
        
        for ( int i = 0 ; i < graph.getEdgeList().size() ; i ++){
            amnesia.config.DebugOutput.println("From = " + graph.getEdgeList().get(i).getFrom() + "\t to = " + graph.getEdgeList().get(i).getTo() );
            
        }*/
        ArrayList<Edge> list = graph.getEdgeList();
        Collections.sort(list, new Comparator<Edge>() {
            @Override
            public int compare(Edge s1, Edge s2) {
                return s1.getTo().compareToIgnoreCase(s2.getTo());
            }
        });
        
        graph.setEdgeList(list);
        
        
        return graph;
    }

    @Override
    public String checkHier(Data d,int col) {
        String str = "Ok";
        if(d instanceof DiskData){
            DiskData diskData = (DiskData) d;
            Set<Double> values = new HashSet();
            for(int i=0; i<this.height; i++){
                values.addAll(this.allParents.get(i));
            }
            List<Double> missingValues = diskData.checkValues(values, col);
            if(!missingValues.isEmpty()){
                String originalValues = "";
                String realValue = "";
                for(int i=0; i<missingValues.size(); i++){
                    if(Double.isNaN(missingValues.get(i)) || missingValues.get(i).equals(2147483646.0)){
                        if(this.getParent(2147483646.0) == null){
                           return "Some values are empty, and the hierarchy \""+this.name+"\" has no node (null) for them." ;
                        }
                        missingValues.remove(i);
                    }
                }
                if(missingValues.size() == 1){
                    realValue = this.dictData.getIdToString(missingValues.get(0).intValue());
                    if(realValue == null){
                        realValue = this.dict.getIdToString(missingValues.get(0).intValue());
                    }
                    return "The value \""+realValue+"\" is not in the hierarchy \""+this.name+"\".";
                }
                else if(!missingValues.isEmpty()){
                    
                    for(Double missingValue : missingValues) {
                        realValue = this.dictData.getIdToString(missingValue.intValue());
                        if(realValue == null){
                            realValue = this.dict.getIdToString(missingValue.intValue());
                        }
                        originalValues += realValue +", ";
                    }
                    return "The values "+originalValues.substring(0, originalValues.length() - 1)+" are not in the hierarchy \""+this.name+"\".";
                }
            }
        }
        else if(d instanceof SETData){
            double[][] dataset = d.getDataSet();
            for(int i=0; i<dataset.length; i++){
                for(int j=0; j<dataset[i].length; j++){
                    Double parent = this.parents.get(dataset[i][j]);
                    if(parent == null && root.doubleValue()!=dataset[i][j]){
                        String value = d.getDictionary().getIdToString((int)dataset[i][j]);
                        if(value == null){
                            amnesia.config.DebugOutput.println("Null in dictionary");
                            value = dict.getIdToString((int)dataset[i][j]);
                        }
                        if(value.equals("NaN")){
                            if(this.parents.get(2147483646.0)==null){
                                return "Some values are empty or not dates, and the hierarchy \""+this.name+"\" has no node (null) for them."; 
                            }
                        }
                        else{
                            
                            return "The value \""+value+"\" is not in the hierarchy \""+this.name+"\".";
                        }
                    }
                }
            }
            
        }
        else if(d instanceof RelSetData){
            RelSetData relsetData = (RelSetData) d;
            double[][] dataset;
            if(relsetData.getSetColumn() == col){
                dataset = relsetData.getSet();
                for(int i=0; i<dataset.length; i++){
                    for(int j=0; j<dataset[i].length; j++){
                        Double parent = this.parents.get(dataset[i][j]);
                        if(parent == null && root.doubleValue()!=dataset[i][j]){
                            String value = relsetData.getDictionary().getIdToString((int)dataset[i][j]);
                            if(value == null){
                                value = dict.getIdToString((int)dataset[i][j]);
                            }
                            if(value.equals("NaN")){
                                if(this.parents.get(2147483646.0)==null){
                                    return "Some values are empty or not dates, and the hierarchy \""+this.name+"\" has no node (null) for them."; 
                                }
                            }
                            else{
                                
                                return "The value \""+value+"\" of the column "+d.getColumnByPosition(col)+" is not in the hierarchy \""+this.name+"\".";
                            }
                        }
                    }
                }
            }
            else{
                dataset = relsetData.getDataSet();
                for(int i=0; i<dataset.length; i++){
                    Double parent = this.parents.get(dataset[i][col]);
                    if(parent == null && root.doubleValue()!=dataset[i][col]){
                        String value = relsetData.getDictionary().getIdToString((int)dataset[i][col]);
                        if(value == null){
                            value = dict.getIdToString((int)dataset[i][col]);
                        }
                        return "Value \""+value+"\"  in "+d.getColumnByPosition(col)+" column is not defined in the hierarchy \""+this.name+"\"";
                    }
                }
            }
        }
        else{
            double[][] dataset = d.getDataSet();
            for(int i=0; i<dataset.length; i++){
                Double parent = this.parents.get(dataset[i][col]);
                if(parent==null){
                    String value = d.getDictionary().getIdToString((int)dataset[i][col]);
                    if(value == null){
                        value = dict.getIdToString((int)dataset[i][col]);
                    }
                    if(dataset[i][col]!= root.doubleValue()){
                        return "Value "+value+" in "+d.getColumnByPosition(col)+" column is not defined in the hierarchy \""+this.name+"\"";
                    }
                }
            }
        }
        
        return str;
    }

    @Override
    public Double getParent(Date d) {
        throw new UnsupportedOperationException("Not supported yet."); //To change body of generated methods, choose Tools | Templates.
    }

    @Override
    public int translateDateViaLevel(int level) {
        throw new UnsupportedOperationException("Not supported yet."); //To change body of generated methods, choose Tools | Templates.
    }

    @Override
    public List<Double> getNodesInLevel(int level) {
        throw new UnsupportedOperationException("Not supported yet."); //To change body of generated methods, choose Tools | Templates.
    }

    @Override
    public void setDictionaryData(DictionaryString dict) {
        throw new UnsupportedOperationException("Not supported yet."); //To change body of generated methods, choose Tools | Templates.
    }

    @Override
    public void setLevel(int l) {
        this.levelFlash = l;
    }
    
    @Override
    public void setpLevel(int ti,int l) {
        if(ti < 0){
            this.levelpFlash = null;
            return;
        }
        
//        if(this.levelpFlash == null){
//            this.levelpFlash = new HashMap();
//        }
        this.levelpFlash.put(ti, l);
    }
    
    

    @Override
    public Map<Integer, Set<Double>> getLeafNodesAndParents() {
//        throw new UnsupportedOperationException("Not supported yet."); //To change body of generated methods, choose Tools | Templates.
        Set<Double> leaves = new HashSet<Double>(),parentLeaves = new HashSet<Double>();
        boolean isParentLeaf = true;
        for(Entry<Integer,ArrayList<Double>> entry : this.allParents.entrySet()){
            List<Double> nodesInLevel = entry.getValue();
            if(entry.getKey() != height-1){
                for(Double node : nodesInLevel){
                    if(this.children.get(node) == null){
                        leaves.add(node);
                        List<Double> brothers = this.children.get(this.parents.get(node));
                        isParentLeaf = true;
                        for(Double brother : brothers){
                            if(this.children.containsKey(brother)){
                                isParentLeaf = false;
                                break;
                            }
                        }
                        if(isParentLeaf){
                            parentLeaves.add(this.parents.get(node));
                        }
                    }
                    
                }
            }
            
            if(entry.getKey() == height-2){
                parentLeaves.addAll(nodesInLevel); 
            }
            else if(entry.getKey() == height-1){
                leaves.addAll(nodesInLevel);
            }
        }
        Map<Integer,Set<Double>> nodesAndParents = new HashMap();
        nodesAndParents.put(0, leaves);
        nodesAndParents.put(1, parentLeaves);
        return nodesAndParents;
    }
    
    public void replaceHierValues(Integer id, Integer oldId){
        /// children stats parents allParents
//        amnesia.config.DebugOutput.println("Edv mpainei gia sync");
        if(this.children.containsKey(oldId.doubleValue())){
            List<Double> childrenList = this.children.get(oldId.doubleValue());
            this.children.remove(oldId.doubleValue());
            this.children.put(id.doubleValue(), childrenList);
        }
        
        for(Entry<Double,List<Double>> entryChildren: this.children.entrySet()){
            if(entryChildren.getValue().contains(oldId.doubleValue())){
                entryChildren.getValue().remove(oldId.doubleValue());
                entryChildren.getValue().add(id.doubleValue());
                break;
            }
        }
        
        if(this.parents.containsKey(oldId.doubleValue())){
            Double parent = this.parents.get(oldId.doubleValue());
            this.parents.remove(oldId.doubleValue());
            this.parents.put(id.doubleValue(), parent);
        }
        
        if(this.parents.containsValue(oldId.doubleValue())){
            for(Entry<Double,Double> entryParents : this.parents.entrySet()){
                if(entryParents.getValue() == oldId.doubleValue()){
                    this.parents.put(entryParents.getKey(), id.doubleValue());
                }
            }
        }
        
        for(Entry<Integer,ArrayList<Double>> entryLevels : this.allParents.entrySet()){
            ArrayList<Double> levelList = entryLevels.getValue();
            if(levelList.contains(oldId.doubleValue())){
                levelList.remove(oldId.doubleValue());
                levelList.add(id.doubleValue());
            }
        }
        
        if(this.stats.containsKey(oldId.doubleValue())){
            NodeStats tempStats = this.stats.get(oldId.doubleValue());
            this.stats.remove(oldId.doubleValue());
            this.stats.put(id.doubleValue(), tempStats);
        }
        
//        amnesia.config.DebugOutput.println("Edw vgainei gia sync");
        
    }
    
    public void findValue(Integer id, String value){ /// dict hier id=value
        Integer newId = this.dictData.getMaxUsedId() > this.dict.getMaxUsedId() ? this.dictData.getMaxUsedId()+1 : this.dict.getMaxUsedId()+1;
        if(dictData.containsString(value)){
            this.dictData.replace(value, newId, id);    
        }
        this.dict.replace(value, newId, id);
        replaceHierValues(newId,id);
    }
    
    public void setId(Integer id,String value){
        if(this.dict.containsId(id) && !this.dict.getIdToString().get(id).equals(value)){
            findValue(id,this.dict.getIdToString().get(id));
            this.dict.replace(value, id, this.dict.getStringToId(value));
        }
        else if(!this.dict.containsId(id) && this.dict.containsString(value)){
            this.dict.replace(value, id, this.dict.getStringToId(value));
            
        }
        replaceHierValues(id,this.dict.getStringToId(value));
//        else if(!this.dict.containsId(id)){
//            this.dict.putIdToString(id, value);
//            this.dict.putStringToId(value, id);
//        }
    }

    @Override
    public void syncDictionaries(Integer column, Data data) {
//        throw new UnsupportedOperationException("Not supported yet."); //To change body of generated methods, choose Tools | Templates.
//        Map<String,Integer> stringToIdData = new HashMap(this.dictData.getStringToId());
        Map<Integer,String> idToStringData = new HashMap(this.dictData.getIdToString());
        Map<String,Integer> newValues = new HashMap();
        double[][] dataset;
        boolean set=false;
        if(data instanceof RelSetData){
            RelSetData relData = (RelSetData) data;
            if(column == relData.getSetColumn()){
               dataset = relData.getSet();
               set = true;
            }
            else{
                dataset = relData.getDataSet();
            }
        }
        else if(data instanceof SETData){
            dataset = data.getDataSet();
            set = true;
        }
        else if(data instanceof DiskData){
            return;
        }
        else{
            dataset = data.getDataSet();
            
        }
        
        if(!set){
            for(int i=0; i<dataset.length; i++){
                double value = dataset[i][column];
                String strValue = idToStringData.get((int)value);
                if(!newValues.containsKey(strValue)){
                    if(dict.containsString(strValue) && value != dict.getStringToId(strValue).doubleValue()){
                        Integer newId = this.dictData.getMaxUsedId() > this.dict.getMaxUsedId() ? this.dictData.getMaxUsedId()+1 : dict.getMaxUsedId()+1;
                        this.dictData.replace(strValue, newId, (int)value); 
                        replaceHierValues(newId,this.dict.getStringToId(strValue));
                        dict.replace(strValue, newId, this.dict.getStringToId(strValue));
                        dataset[i][column] = newId;
                        newValues.put(strValue, newId);
                    }
                }
                else{
                    dataset[i][column] = newValues.get(strValue);
                }
            }
        }
        else{
            for(int i=0; i<dataset.length; i++){
                for(int j=0; j<dataset[i].length; j++){
                    double value = dataset[i][j];
                    String strValue = idToStringData.get((int)value);
                    if(!newValues.containsKey(strValue)){
//                        amnesia.config.DebugOutput.println("Mpainbei set");
                        if(this.dict.containsString(strValue) && value != this.dict.getStringToId(strValue).doubleValue()){
                            Integer newId = this.dictData.getMaxUsedId() > this.dict.getMaxUsedId() ? this.dictData.getMaxUsedId()+1 : this.dict.getMaxUsedId()+1;
                            this.dictData.replace(strValue, newId, (int)value); 
                            replaceHierValues(newId,this.dict.getStringToId(strValue));
                            this.dict.replace(strValue, newId, this.dict.getStringToId(strValue));
                            dataset[i][j] = newId;
                            newValues.put(strValue, newId);
                        }
                    }
                    else{
                        dataset[i][j] = newValues.get(strValue);
                    }
                }
            }
        }
        
        
//        for(Entry<String,Integer> entryData : stringToIdData.entrySet()){
//            if(this.dict.containsString(entryData.getKey())){
//                if(!this.dict.getStringToId(entryData.getKey()).equals(entryData.getValue())){
////                    setId(entryData.getValue(),entryData.getKey());
//                    
////                    amnesia.config.DebugOutput.println("hier "+this.dict.getStringToId(entryData.getKey())+" data "+entryData.getValue()+" string "+entryData.getKey());
//                    
////                    Integer newId = this.dictData.getMaxUsedId() > this.dict.getMaxUsedId() ? this.dictData.getMaxUsedId()+1 : this.dict.getMaxUsedId()+1;
////                    this.dictData.replace(entryData.getKey(), newId, entryData.getValue()); 
////                    replaceHierValues(newId,this.dict.getStringToId(entryData.getKey()));
////                    this.dict.replace(entryData.getKey(), newId, this.dict.getStringToId(entryData.getKey()));
//                    
//                }
//            }
//        }
    }

    @Override
    public int findCommonHeight(Double n1, Double n2) {
        if(n1.equals(root)){
            return this.getLevel(root.doubleValue());
        }
        int height1 = this.getLevel(n1.doubleValue());
        int height2 = this.getLevel(n2.doubleValue());
//        amnesia.config.DebugOutput.println("Searching common str "+n1+" and "+n2);
        if(n1.equals(n2)){
//            amnesia.config.DebugOutput.println("Common str "+n1+" with height "+height1);
            return height1;
        }
        else{
            while(height1 > height2){
                n2 = this.getParent(n2);
                height2 = this.getLevel(n2.doubleValue());
            }
            
            while(height2 > height1){
                n1 = this.getParent(n1);
                height1 = this.getLevel(n1.doubleValue());
            }
            
            if(n1.equals(n2)){
//                amnesia.config.DebugOutput.println("Common str "+n1+" with height "+height1);
                return height2;
            }
            
            while(!n1.equals(n2)){
                n1 = this.getParent(n1);
                n2 = this.getParent(n2);
                height2 = this.getLevel(n2.doubleValue());
                height1 = this.getLevel(n1.doubleValue());
            }
            
//            amnesia.config.DebugOutput.println("Common str "+n1+" with height "+height1);
            return height1;
            
        }
    }

    @Override
    public Double findCommon(Double n1, Double n2) {
        if(n1.equals(root) || n2.equals(root)){
            return root;
        }
        int height1 = this.getLevel(n1.doubleValue());
        int height2 = this.getLevel(n2.doubleValue());
        
//        amnesia.config.DebugOutput.println("Searching common anc str "+n1+" and "+n2);
        if(n1.equals(n2)){
//            amnesia.config.DebugOutput.println("Common anc str "+n1+" with height "+height1);
            return n1;
        }
        else{
            while(height1 > height2){
                n2 = this.getParent(n2);
                height2 = this.getLevel(n2.doubleValue());
            }
            
            while(height2 > height1){
                n1 = this.getParent(n1);
                height1 = this.getLevel(n1.doubleValue());
            }
            
            if(n1.equals(n2)){
//                amnesia.config.DebugOutput.println("Common anc str "+n1+" with height "+height1);
                return n1;
            }
            
            while(!n1.equals(n2)){
                n1 = this.getParent(n1);
                n2 = this.getParent(n2);
                height2 = this.getLevel(n2.doubleValue());
                height1 = this.getLevel(n1.doubleValue());
            }
            
//            amnesia.config.DebugOutput.println("Common anc str "+n1+" with height "+height1);
            return n1;
            
        }
    }

    @Override
    public void clearAprioriStructures() {
        allParentIds = new HashMap();
        parentsInteger = null;
    }

    @Override
    public Double getParent(Double v, Integer k) {
        throw new UnsupportedOperationException("Not supported yet."); //To change body of generated methods, choose Tools | Templates.
    }

    @Override
    public Integer getPopulation(double v) {
        throw new UnsupportedOperationException("Not supported yet."); //To change body of generated methods, choose Tools | Templates.
    }

    @Override
    public Integer getPopulation(Double rd) {
        throw new UnsupportedOperationException("Not supported yet."); //To change body of generated methods, choose Tools | Templates.
    }

    @Override
    public void createLevelsMap(){
        levelpFlash = Collections.synchronizedMap(new HashMap());
    }

    

    

    

    
    
}   
