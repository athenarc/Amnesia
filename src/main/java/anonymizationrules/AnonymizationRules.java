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
package anonymizationrules;

import java.io.BufferedReader;
import java.io.FileNotFoundException;
import java.io.FileReader;
import java.io.IOException;
import java.io.PrintWriter;
import java.io.UncheckedIOException;
import java.io.UnsupportedEncodingException;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;
import javax.swing.JTable;
import javax.swing.table.TableModel;
import data.Data;
import data.RelSetData;
import dictionary.DictionaryString;
import anonymizeddataset.AnonymizedDataset;
import hierarchy.Hierarchy;
import hierarchy.distinct.HierarchyImplString;
import hierarchy.ranges.RangeDate;
import hierarchy.ranges.RangeDouble;
import java.io.FileInputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashMap;
import org.springframework.util.StringUtils;


/**
 * Class to keep anonymization rules
 * @author jimakos
 */
public class AnonymizationRules {
    Map<String, Map<String,String>> anonymizedRules = null;

    public AnonymizationRules (){
        this.anonymizedRules = new HashMap<String,Map<String,String>>();
    }
    
    
    /**
     * Imports anonymization rules from file
     * @param inputFile
     * @return returns false in case of an error
     * @throws IOException
     */
    public boolean importRules(String inputFile) throws IOException{
        String del = "->";
        Map<String,String> rules = null;
        String columnName = null;
        
//        amnesia.config.DebugOutput.println("inputfile = " + inputFile);
        
        try(BufferedReader br = new BufferedReader(new InputStreamReader(new FileInputStream(inputFile),StandardCharsets.UTF_8))){
            String line = br.readLine();
            if(line != null && line.startsWith("\uFEFF")){
                line = line.substring(1);
            }
            if (line == null || !line.equals("Anonymization rules:")){
                return false;
            }
            while ((line = br.readLine()) != null) {
                if(!line.equals("")){
                    columnName = line;
                    rules = new HashMap<>();
                    while ((line = br.readLine()) != null && !line.equals("")) {
                        // The last "->": a value may contain one. What is taken for the original value can
                        // only be too long, and then it has no rule.
                        int pos = line.lastIndexOf(del);
                        if(pos < 0){
                            return false;
                        }
                        rules.put(line.substring(0, pos), line.substring(pos + del.length()));
                    }
                    anonymizedRules.put(columnName, rules);
                }
            }
        }
        return true;
    }

    /**
     * Creates rules for a specified column
     * @param column column to create rules for
     * @param initTable initial table
     * @param anonymizedTable anonymized table
     * @param qids
     * @param suppressedValues
     * @return a map with keys the initial values and value the anonymized values
     */
    public  Map<String, String> createRules(Integer column, Data data, int[] qids, Map<Integer, Set<String>> suppressedValues,Map<Integer, Hierarchy> quasiIdentifiers, int level) throws ParseException{
        Map<String,String> map = new HashMap<>();
        String type = data.getColNamesType().get(column);
        Hierarchy hierarchy = quasiIdentifiers.get(column);
        hierarchy.setLevel(level);
        for(double[] record : data.getDataSet()){
            double value = record[column];
            String original;
            if(type.contains("int")){
                original = value == 2147483646.0 ? "" : String.valueOf((int) value);
            }
            else if(type.contains("double")){
                original = Double.isNaN(value) ? "" : String.valueOf(value);
            }
            else{
                original = data.getDictionary().getIdToString((int) value);
                if(original == null){
                    original = HierarchyImplString.getWholeDictionary().getIdToString((int) value);
                }
                if(original.equals("NaN")){
                    original = "";
                }
            }
            if(!map.containsKey(original)){
                map.put(original, AnonymizedDataset.exportedValue(data, column, value, hierarchy, level).toString());
            }
        }
        return map;
    }

    private static boolean isSuppressed(Object[] data, int[] qids, Map<Integer, Set<String>> suppressedValues){
        
        if (suppressedValues == null)
            return false;
        
        Object[] checkArr = new Object[1];
        
        //check for each and every qid if is suppressed
        for(int i=0; i<qids.length; i++){
            Set<String> suppressed = suppressedValues.get(qids[i]);
            if(suppressed != null){
                checkArr[0] = data[i];
                if(suppressed.contains(java.util.Arrays.toString(checkArr)))
                    return true;
            }
        }
        
        //check for all qids combined
        Set<String> suppressed = suppressedValues.get(-1);
        if(suppressed != null){
            if(suppressed.contains(java.util.Arrays.toString(data))){
                return true;
            }
        }
        
        return false;
    }
    
    public Map<String, Map<String, String>> getAnonymizedRules() {
        return anonymizedRules;
    }
    
    
    public void setAnonymizedRules(Map<String, Map<String, String>> anonymizeRules) {
        this.anonymizedRules = anonymizeRules;
    }
    
    public void setColumnRules(String columnName, Map<String, String> rules){
        this.anonymizedRules.put(columnName, rules);
    }
    
    public void print(){
        for(String s1 : this.anonymizedRules.keySet()){
            amnesia.config.DebugOutput.println(s1);
            Map<String, String> map = this.anonymizedRules.get(s1);
            for(String s2 : map.keySet()){
                amnesia.config.DebugOutput.println(s2 + " -> " + map.get(s2));
            }
            amnesia.config.DebugOutput.println();
        }
    }
    
    public Set<String> getKeyset(){
        return this.anonymizedRules.keySet();
    }
    
    /**
     * Gets the anonymized value for a specific value in a column
     * @param column the column of the value
     * @param key the value for which to return the anonymized value
     * @return the anonymized value of key
     */
    public String get(String column, String key){
        Map<String, String> map = this.anonymizedRules.get(column);
        if(map == null){
            return null;
        }
        
        return map.get(key);
    }
    
    public void export(String file, Data data, int[] qids,Map<Integer, Set<String>> suppressedValues, Map<Integer, Hierarchy> quasiIdentifiers, String solutionNode) throws ParseException{
        int[] transformation = null;
        
        if ( solutionNode != null){
            if (solutionNode.contains(",")){
                String[]temp = solutionNode.split(",");
                transformation = new int[temp.length];
                for ( int i = 0 ; i < temp.length ; i ++){
                    transformation[i] = Integer.parseInt(temp[i]);
                }
            }
            else{
                transformation = new int[1];
                transformation[0] = Integer.parseInt(solutionNode);
            }
        }
        
        try {
            try (PrintWriter writer = new PrintWriter(file, "UTF-8")) {
                writer.println("Anonymization rules:");
                int counter = 0;
                for(Integer qid : qids){
                    
                    //create rules for the column
                    String columnName = data.getColumnByPosition(qid);
                    
                    Map<String, String> map = createRules( qid, data, qids, suppressedValues, quasiIdentifiers,transformation[counter]);
                    
                    //write rules to file
                    writer.println(columnName);
                    String del = "->";
                    
                    for (Map.Entry<String, String> entry : map.entrySet()){
                        writer.print(entry.getKey()  + del + entry.getValue() + "\n");
                    }
                    
                    counter++;
                    writer.println();
                    writer.flush();
                }
                writer.close();
            }
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }
    
    /**
     * export anonymization rules for set-valued data
     * @param file
     * @param dataset
     * @param rules
     * @param qis
     */
    public void export(String file, Data dataset, Map<Double, Double> rules, Map<Integer, Hierarchy> qis){
        try {
            try (PrintWriter writer = new PrintWriter(file, "UTF-8")) {
                writer.println("Anonymization rules:");
//                DictionaryString dict = qis.get(0).getDictionary();
                DictionaryString dictionary = dataset.getDictionary();
                String columnName = dataset.getColumnByPosition(0);
                writer.println(columnName);
                Set<Double> visited = new HashSet<Double>();
                double data[][] = dataset.getDataSet();
                
                String del = "->";
                int counter = 1;
                /*for(Entry<Double, Double> entry : rules.entrySet()){
                    writer.println(dictionary.getIdToString(entry.getKey().intValue()) +
                    del + dictionary.getIdToString(entry.getValue().intValue()));
                    counter ++;
                }*/
                for(int i=0; i<data.length; i++){
                    for(int j=0; j<data[i].length; j++){
                        if(!visited.contains(data[i][j])){
//                            amnesia.config.DebugOutput.println(dictionary.getIdToString((int) data[i][j])+" data value "+data[i][j]);
                            Double numAnonymValue = rules.get(data[i][j]);
                            if(numAnonymValue==null){
                                numAnonymValue = data[i][j];
                            }
                            
                            String anonymValue  = qis.get(0).getDictionary().getIdToString(numAnonymValue.intValue()) == null ? dictionary.getIdToString(numAnonymValue.intValue()) : qis.get(0).getDictionary().getIdToString(numAnonymValue.intValue());
                            String original = dictionary.getIdToString((int) data[i][j]);
                            writer.println((original == null ? qis.get(0).getDictionary().getIdToString((int) data[i][j]) : original) + del + anonymValue);
                            visited.add(data[i][j]);
                        }
                    }
                }
                
//                for(Entry<Double, Double> entry : rules.entrySet()){
//                    if(dictionary.getIdToString(entry.getKey().intValue())!=null){
//                        writer.println(dictionary.getIdToString(entry.getKey().intValue()) +
//                        del + qis.get(0).getDictionary().getIdToString(entry.getValue().intValue()));
//                    }
//                    counter ++;
//                }
                
                writer.close();
                
            }
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }
    
    public void exportRelSet(String file,Data dataset, Map<Integer, Map<Object,Object>> rules, Map<Integer, Hierarchy> qis){
        RelSetData data = (RelSetData) dataset;
        Map <Integer,String> colNamesType = dataset.getColNamesType();
        DictionaryString dictionary = dataset.getDictionary();
        Map<Integer,Set<Double>> visited = new HashMap();
        Set<Double> visitedSet = new HashSet<Double>();
        
        try (PrintWriter writer = new PrintWriter(file, "UTF-8")) {
            writer.println("Anonymization rules:");
            
            for(Integer quasiIdentifier : qis.keySet()){
                Map<Object,Object> columnResults = rules.get(quasiIdentifier);
                Entry<Integer,Map<Object,Object>> entry = Map.entry(quasiIdentifier, columnResults == null ? new HashMap<>() : columnResults);
                String columnName = dataset.getColumnByPosition(entry.getKey());
                writer.println();
                writer.println(columnName);
                String del = "->";
                double[][] relationalValues = data.getDataSet();
//                for(Entry<Object, Object> entryRules : entry.getValue().entrySet()){
                    if(colNamesType.get(entry.getKey()).equals("set")){
                        double[][] setValues = data.getSet();
                        for(int i=0; i<setValues.length; i++){
                            for(int j=0; j<setValues[i].length; j++){
                                if(!visitedSet.contains(setValues[i][j])){
                                    Double numAnonymValue = (Double) entry.getValue().get(setValues[i][j]);
                                    if(numAnonymValue == null){
                                        numAnonymValue = setValues[i][j];
                                    }


                                    String anonymValue = qis.get(entry.getKey()).getDictionary().getIdToString(numAnonymValue.intValue()) == null ? dictionary.getIdToString(numAnonymValue.intValue()) : qis.get(entry.getKey()).getDictionary().getIdToString(numAnonymValue.intValue());
                                    String originalVal = dictionary.getIdToString((int)setValues[i][j]) == null ? qis.get(entry.getKey()).getDictionary().getIdToString((int)setValues[i][j]) : dictionary.getIdToString((int)setValues[i][j]);
                                    writer.println(originalVal + del + anonymValue);
                                    visitedSet.add(setValues[i][j]);
                                }
                                
                            }
                        }
//                        if(dictionary.getIdToString(((Double)entryRules.getKey()).intValue())!=null){
//                            writer.println(dictionary.getIdToString(((Double)entryRules.getKey()).intValue()) +
//                            del + qis.get(entry.getKey()).getDictionary().getIdToString(((Double)entryRules.getValue()).intValue()));
//                        }
                    }
                    else{
                        for(int i=0; i<relationalValues.length; i++){
                            if(colNamesType.get(entry.getKey()).equals("int")){
                                Set<Double> visitedValues = visited.get(entry.getKey());
                                if(visitedValues == null){
                                    visitedValues = new HashSet<Double>();
                                }
                                if(!visitedValues.contains(relationalValues[i][entry.getKey()])){
                                    if(qis.get(entry.getKey()).getHierarchyType().equals("range")){
                                        Object anonymValue =  entry.getValue().get(relationalValues[i][entry.getKey()]);
                                        if(anonymValue == null){
                                            writer.println(((int)relationalValues[i][entry.getKey()]) + del + ((int)relationalValues[i][entry.getKey()]));
                                        }
                                        else if(anonymValue instanceof Double){
                                            Double anonymNumValue = (Double) anonymValue;
                                            if(anonymNumValue == 2147483646.0 || anonymNumValue.isNaN()){
                                                Object value = entry.getValue().get(new RangeDouble(Double.NaN,Double.NaN));
                                                if(value instanceof RangeDouble){
                                                    writer.println("(null)" + del +  ((RangeDouble)entry.getValue().get(new RangeDouble(Double.NaN,Double.NaN))).toString());
                                                }
                                                else{
                                                    writer.println("(null)" + del + "(null)");
                                                }
                                            }
                                            else{
                                                writer.println(((int)relationalValues[i][entry.getKey()]) + del + ((int)relationalValues[i][entry.getKey()]));
                                            }
                                        }
                                        else{
                                            writer.println(((int)relationalValues[i][entry.getKey()]) + del + anonymValue.toString());
                                        }
                                    }
                                    else{
                                        String anonymValue = "";
                                        Object numanonymValue = entry.getValue().get(relationalValues[i][entry.getKey()]);
                                        if(numanonymValue == null){
                                            writer.println(((int) relationalValues[i][entry.getKey()]) + del + ((int) relationalValues[i][entry.getKey()]));
                                        }
                                        try{
                                            anonymValue = Integer.toString(((Double)entry.getValue().get(relationalValues[i][entry.getKey()])).intValue());
                                        }catch(ClassCastException e){
                                            anonymValue = Integer.toString(((Integer)entry.getValue().get(relationalValues[i][entry.getKey()])));
                                        }
                                        
                                        if(relationalValues[i][entry.getKey()] == 2147483646.0 || ((Double)relationalValues[i][entry.getKey()]).isNaN()){
                                            writer.println("(null)" + del + anonymValue);
                                        }
                                        else{
                                            writer.println(((int) relationalValues[i][entry.getKey()]) + del + anonymValue);
                                        }

                                    }
                                    visitedValues.contains(relationalValues[i][entry.getKey()]);
                                    visited.put(entry.getKey(), visitedValues);
                                }
                                
                            }
                            else if(colNamesType.get(entry.getKey()).equals("double")){
                                Set<Double> visitedValues = visited.get(entry.getKey());
                                if(visitedValues == null){
                                    visitedValues = new HashSet<Double>();
                                }
                                if(!visitedValues.contains(relationalValues[i][entry.getKey()])){
                                    if(qis.get(entry.getKey()).getHierarchyType().equals("range")){
                                        Object anonymValue =  entry.getValue().get(relationalValues[i][entry.getKey()]);
                                        if(anonymValue == null){
                                            writer.println((relationalValues[i][entry.getKey()]) + del + (relationalValues[i][entry.getKey()]));
                                        }
                                        else if(anonymValue instanceof Double){
                                            Double anonymNumValue = (Double) anonymValue;
                                            if(anonymNumValue == 2147483646.0 || anonymNumValue.isNaN()){
                                                Object value = entry.getValue().get(new RangeDouble(Double.NaN,Double.NaN));
                                                if(value instanceof RangeDouble){
                                                    writer.println("(null)" + del +  ((RangeDouble)entry.getValue().get(new RangeDouble(Double.NaN,Double.NaN))).toString());
                                                }
                                                else{
                                                    writer.println("(null)" + del + "(null)");
                                                }
                                            }
                                            else{
                                                writer.println(relationalValues[i][entry.getKey()] + del + anonymNumValue);
                                            }
                                        }
                                        else{
                                            writer.println((relationalValues[i][entry.getKey()]) + del + ((RangeDouble)anonymValue).toString());
                                        }
                                    }
                                    else{
                                        Object anonymValue = entry.getValue().get(relationalValues[i][entry.getKey()]);
                                        if(anonymValue == null){
                                            writer.println((relationalValues[i][entry.getKey()]) + del + (relationalValues[i][entry.getKey()]));
                                        }
                                        else{
                                            if(relationalValues[i][entry.getKey()] == 2147483646.0 || ((Double)relationalValues[i][entry.getKey()]).isNaN()){
                                                writer.println("(null)" + del + (anonymValue.equals(Double.NaN) ? "(null)" : anonymValue));
                                            }
                                            else{
                                                writer.println((relationalValues[i][entry.getKey()]) + del + anonymValue);
                                            }
                                        }  
                                    }
                                    visitedValues.add(relationalValues[i][entry.getKey()]);
                                    visited.put(entry.getKey(), visitedValues);
                                }
                            }
                            else{
                                Set<Double> visitedValues = visited.get(entry.getKey());
                                if(visitedValues == null){
                                    visitedValues = new HashSet<Double>();
                                }
                                if(!visitedValues.contains(relationalValues[i][entry.getKey()])){
                                    if(qis.get(entry.getKey()).getHierarchyType().equals("range")){
                                        Object anonymValue = entry.getValue().get(relationalValues[i][entry.getKey()]);
                                        if(anonymValue == null){
                                            writer.println((dictionary.getIdToString((int)relationalValues[i][entry.getKey()])) + del + dictionary.getIdToString((int)relationalValues[i][entry.getKey()]));
                                        }
                                        else{
                                            if(anonymValue instanceof Double && ((Double)anonymValue) == 2147483646.0){
                                                RangeDate rd = ((RangeDate)entry.getValue().get(new RangeDate(null,null)));
                                                writer.println((dictionary.getIdToString((int)relationalValues[i][entry.getKey()])) + del + rd.dateToString(qis.get(entry.getKey()).translateDateViaLevel(qis.get(entry.getKey()).getHeight() - qis.get(entry.getKey()).getLevel(rd))));  

                                            }
                                            else if(!(anonymValue instanceof RangeDate)){
                                                writer.println((dictionary.getIdToString((int)relationalValues[i][entry.getKey()])) + del + dictionary.getIdToString((int)relationalValues[i][entry.getKey()]));  

                                            }
                                            else{
                                                RangeDate rd = (RangeDate) anonymValue;
                                                writer.println((dictionary.getIdToString((int)relationalValues[i][entry.getKey()])) + del + rd.dateToString(qis.get(entry.getKey()).translateDateViaLevel(qis.get(entry.getKey()).getHeight() - qis.get(entry.getKey()).getLevel(rd))));  
                                            }
                                        }
                                    }
                                    else{
                                        Object anonymValue = entry.getValue().get(relationalValues[i][entry.getKey()]);
                                        if(anonymValue == null){
                                            writer.println((dictionary.getIdToString((int)relationalValues[i][entry.getKey()])) + del + dictionary.getIdToString((int)relationalValues[i][entry.getKey()]));
                                        }
                                        else{
                                            Double numanonymValue  = (Double) anonymValue;
                                            String stranonymValue = qis.get(entry.getKey()).getDictionary().getIdToString(numanonymValue.intValue()) == null ? dictionary.getIdToString(numanonymValue.intValue()) :  qis.get(entry.getKey()).getDictionary().getIdToString(numanonymValue.intValue());
                                            writer.println((dictionary.getIdToString((int)relationalValues[i][entry.getKey()])) + del + stranonymValue);
                                        }
                                    }
                                    visitedValues.add(relationalValues[i][entry.getKey()]);
                                    visited.put(entry.getKey(), visitedValues);
                                }
                                
//                                if(dictionary.getIdToString(((Double)entryRules.getKey()).intValue())!=null){
//                                    if(qis.get(entry.getKey()).getHierarchyType().equals("range")){
//                                        RangeDate rd = (RangeDate) entryRules.getValue();
//                                        writer.println(dictionary.getIdToString(((Double)entryRules.getKey()).intValue()) +
//                                            del + rd.dateToString(qis.get(entry.getKey()).translateDateViaLevel(qis.get(entry.getKey()).getHeight() - qis.get(entry.getKey()).getLevel(rd))));  
//                                    }
//                                    else{
//                                        writer.println(dictionary.getIdToString(((Double)entryRules.getKey()).intValue()) +
//                                            del + qis.get(entry.getKey()).getDictionary().getIdToString(((Double)entryRules.getValue()).intValue()));
//                                    }
//                                }
                            }
                        }
                    }
                    
                    
                    
//                    else if(colNamesType.get(entry.getKey()).equals("int")){
//                        visited.clear();
////                        amnesia.config.DebugOutput.println("key "+entryRules.getKey()+" value "+entryRules.getValue());
//                        for(int i=0; i<relationalValues.length; i++){
//                            if(!visited.contains(relationalValues[i][entry.getKey()])){
//                                if(qis.get(entry.getKey()).getHierarchyType().equals("range")){
//                                    RangeDouble anonymValue = (RangeDouble) entry.getValue().get(relationalValues[i][entry.getKey()]);
//                                    if(anonymValue == null){
//                                        writer.println(((int)relationalValues[i][entry.getKey()]) + del + ((int)relationalValues[i][entry.getKey()]));
//                                    }
//                                    else{
//                                        writer.println(((int)relationalValues[i][entry.getKey()]) + del + anonymValue.toString());
//                                    }
//                                }
//                                else{
//                                    String anonymValue = "";
//                                    Object numanonymValue = entry.getValue().get(relationalValues[i][entry.getKey()]);
//                                    if(numanonymValue == null){
//                                        writer.println(((int) relationalValues[i][entry.getKey()]) + del + ((int) relationalValues[i][entry.getKey()]));
//                                    }
//                                    try{
//                                        anonymValue = Integer.toString(((Double)entry.getValue().get(relationalValues[i][entry.getKey()])).intValue());
//                                    }catch(ClassCastException e){
//                                       anonymValue = Integer.toString(((Integer)entry.getValue().get(relationalValues[i][entry.getKey()])));
//                                    }
//                                    writer.println(((int) relationalValues[i][entry.getKey()]) + del + anonymValue);
//
//                                }
//                                visited.contains(relationalValues[i][entry.getKey()]);
//                            }
//                        }
//                        
////                        if(entryRules.getKey()!=null){
////                            if(qis.get(entry.getKey()).getHierarchyType().equals("range")){
////                                writer.println(((Double)entryRules.getKey()).intValue() +
////                                del + ((RangeDouble)entryRules.getValue()).toString());
////                            }
////                            else{
////                                String value = "";
////                                try{
////                                    value = Integer.toString(((Double)entryRules.getValue()).intValue());
////                                }catch(ClassCastException e){
////                                    value =  Integer.toString(((Integer)entryRules.getValue()));
////                                }
////                                writer.println(((Double)entryRules.getKey()).intValue() +
////                                del + value);
////                            }
////                        }
//                    }
//                    else if(colNamesType.get(entry.getKey()).equals("double")){
//                        if(qis.get(entry.getKey()).getHierarchyType().equals("range")){
//                            writer.println(entryRules.getKey() +
//                                del + ((RangeDouble)entryRules.getValue()).toString());
//                        }
//                        else{
//                          writer.println(entryRules.getKey() +
//                            del + entryRules.getValue());  
//                        }
//                        
//                    }
//                    else{
//                        if(dictionary.getIdToString(((Double)entryRules.getKey()).intValue())!=null){
//                            if(qis.get(entry.getKey()).getHierarchyType().equals("range")){
//                                RangeDate rd = (RangeDate) entryRules.getValue();
//                                writer.println(dictionary.getIdToString(((Double)entryRules.getKey()).intValue()) +
//                                    del + rd.dateToString(qis.get(entry.getKey()).translateDateViaLevel(qis.get(entry.getKey()).getHeight() - qis.get(entry.getKey()).getLevel(rd))));  
//                            }
//                            else{
//                                writer.println(dictionary.getIdToString(((Double)entryRules.getKey()).intValue()) +
//                                    del + qis.get(entry.getKey()).getDictionary().getIdToString(((Double)entryRules.getValue()).intValue()));
//                            }
//                        }
//                    }
//                }
                writer.flush();
            }
            writer.flush();
            writer.close();
            
        }catch(IOException e){
            throw new UncheckedIOException(e);
        }
    }
    
    public Date getDateFromString(String tmstmp) throws ParseException{
        Date d = null;
        SimpleDateFormat sf = null;
        
        if ( !tmstmp.equals("NaN")){
        
            if (tmstmp.contains("/")){
                int num = StringUtils.countOccurrencesOf(tmstmp, "/");;
                if ( num == 1){
                    sf = new SimpleDateFormat("MM/yyyy");
                    d = sf.parse(tmstmp);
                }
                else{
                    sf = new SimpleDateFormat("dd/MM/yyyy");
                    d = sf.parse(tmstmp);
                }
            }
            else{
                sf = new SimpleDateFormat("yyyy");
                d = sf.parse(tmstmp);
            }
        }
        else{
            d = null;
        }
        
       /* if (curLevel == 2){
            sf = new SimpleDateFormat("dd/MM/yyyy");
            d = sf.parse(tmstmp);
            
            sf = new SimpleDateFormat("yyyy.MM.dd G 'at' hh:mm:ss z");
            tmstmp = sf.format( d );
            
            d = sf.parse(tmstmp);
            
            amnesia.config.DebugOutput.println("edwwwwwwwwwwwwww = " + d);
            //SimpleDateFormat formatter = new SimpleDateFormat("yyyy.MM.dd G 'at' hh:mm:ss z");
            //amnesia.config.DebugOutput.println("ddddddddddddddd = " + d);
            //d = formatter.parse(d.toString());
            
            //d = new SimpleDateFormat("yyyy.MM.dd G 'at' hh:mm:ss z");
        }*/
        
        return d;
    }
    
}

