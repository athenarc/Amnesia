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
package data;

import anonymizeddataset.AnonymizedDataset;
import exceptions.LimitException;
import exceptions.NotFoundValueException;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonView;
import controller.AppCon;
import java.io.BufferedReader;
import java.io.DataInputStream;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.io.UnsupportedEncodingException;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.logging.Level;
import java.util.logging.Logger;
import javax.swing.JOptionPane;
import javax.swing.JTable;
import javax.swing.table.TableModel;
import dictionary.DictionaryString;
import exceptions.DateParseException;
import hierarchy.Hierarchy;
import hierarchy.distinct.HierarchyImplString;
import hierarchy.ranges.HierarchyImplRangesDate;
import hierarchy.ranges.RangeDate;
import hierarchy.ranges.RangeDouble;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.Serializable;
import java.nio.charset.StandardCharsets;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Hashtable;
import java.util.LinkedHashMap;
import jsoninterface.View;
import java.util.Date;
import java.util.List;
import java.util.Map.Entry;
import java.util.Random;
import java.util.stream.Collectors;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.apache.commons.io.FilenameUtils;




/**
 * A class managing text data
 * @author serafeim
 */
public class TXTData implements Data,Serializable{
    
    @JsonView(View.GetColumnNames.class)
    private String inputFile = null;
    private double dataSet[][] = null;
    private int sizeOfRows = 0;
    private int sizeOfCol = 0;
    private String delimeter = null;
//    private static int counterNamesType=0;
//    private static int counterNamesPosition=0;
    
    @JsonView(View.GetDataTypes.class)
    private Map <Integer,String> colNamesType = null;
    private CheckVariables chVar = null;
    private Map <Integer,String> colNamesPosition = null;
//    private Map <Integer,DictionaryString> dictionary = null;
    private DictionaryString dictionary = null;
    private DictionaryString dictHier = null;
    @JsonView(View.SmallDataSet.class)
    private String[][] smallDataSet;
    @JsonView(View.DataSet.class)
    private ArrayList<LinkedHashMap> data;
    @JsonView(View.SmallDataSet.class)
    private String[][] typeArr;
    @JsonView(View.GetColumnNames.class)
    private String []columnNames = null;
    @JsonView(View.DataSet.class)
    private int recordsTotal;
    @JsonView(View.DataSet.class)
    private int recordsFiltered;
    @JsonView(View.SmallDataSet.class)
    private String errorMessage = null;
    private String[] formatsDate = null;
    private Map<Integer,Integer> randomizedMap;
    @JsonView(View.GetDataTypes.class)
    boolean pseudoanonymized = false;
    private boolean valuesMasked = false;
    @JsonView(View.GetDataTypes.class)
    Map<Integer,String> biggerSample = null;
    
    Map<String,Double> informationLoss;
    
    private static final String[] formats = { 
                "yyyy-MM-dd'T'HH:mm:ss'Z'",   "yyyy-MM-dd'T'HH:mm:ssZ",
                "yyyy-MM-dd'T'HH:mm:ss",      "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
                "yyyy-MM-dd'T'HH:mm:ss.SSSZ", "yyyy-MM-dd HH:mm:ss", 
                "MM/dd/yyyy HH:mm:ss",        "MM/dd/yyyy'T'HH:mm:ss.SSS'Z'", 
                "MM/dd/yyyy'T'HH:mm:ss.SSSZ", "MM/dd/yyyy'T'HH:mm:ss.SSS", 
                "MM/dd/yyyy'T'HH:mm:ssZ",     "MM/dd/yyyy'T'HH:mm:ss", 
                "yyyy:MM:dd HH:mm:ss",        "yyyy/MM/dd", 
                "yyyy:MM:dd HH:mm:ss.SS",      "dd/MM/yyyy",
                "dd MMM yyyy",                "dd-MMM-yyy"};  
                                                
                                                
    
    
    public TXTData(String inputFile, String del,DictionaryString dict){
        recordsTotal = 0;
        this.smallDataSet = null;
        colNamesType = new TreeMap<Integer,String>();
        colNamesPosition = new HashMap<Integer,String>();
        chVar = new CheckVariables();
        dictHier = dict;
        dictionary = new DictionaryString();
        informationLoss = new HashMap();
        this.biggerSample = new HashMap();
        
        this.inputFile = inputFile;
        if ( del == null ){
            delimeter = ",";
        }
        else{
            delimeter = del;
        }
             
    }
    
    public TXTData(DiskData dt){
        
    }

    public TXTData() {
        throw new UnsupportedOperationException("Not supported yet."); //To change body of generated methods, choose Tools | Templates.
    }

    public double[][] getDataSet() {
        return dataSet;
    }

    public String getInputFile() {
        return this.inputFile.substring(this.inputFile.lastIndexOf(File.separator)+1);
    }

    
    

    
    /**
     * Gets the array of the loaded dataset
     * @return 2-dimensional array of the loaded dataset
     */

    
    /*@Override
    public double[][] getData() {
        return data;
    }*/

    
    public Map<Integer, String> getColNamesType() {
//        if(counterNamesType==0){
//            amnesia.config.DebugOutput.println("colNamesType TXT");
//            for (Map.Entry<Integer, String> entry : colNamesType.entrySet()) {
//                amnesia.config.DebugOutput.println(entry.getKey() + ":" + entry.getValue().toString());
//            }
//            counterNamesType++;
//        }
        return colNamesType;
    }
    
    
    @Override
    public void setData(double[][] _dataSet) {
        this.dataSet = _dataSet;
    }
    
    /**
     * Gets the length of the dataset array
     * @return length of the dataset
     */
    
    @JsonIgnore
    @Override
    public int getDataLenght() {
        return dataSet.length;
    }
    
    
    /**
     * Prints the dataset
     */
    @Override
    public void print(){
        int i,j;
        for (i = 0 ; i < dataSet.length ; i ++){
            for (j = 0 ; j < dataSet[i].length ; j++){
                amnesia.config.DebugOutput.print(dataSet[i][j]+",");
            }
            amnesia.config.DebugOutput.println();
        }
    }
    
    /**
     * Executes a preprocessing of the dataset
     */
    @Override
    public void preprocessing() throws LimitException {
        FileInputStream fstream = null;
        DataInputStream in = null;
        BufferedReader br = null;
        String strLine = null;
        String []temp = null;
        int i = 0;
        int counter = -1;
        
        try {
            fstream = new FileInputStream(inputFile);
            in = new DataInputStream(fstream);
            br = new BufferedReader(new InputStreamReader(in,StandardCharsets.UTF_8));
            
            //counts lines of the dataset
            while ((strLine = br.readLine()) != null)   {
                if(!strLine.trim().isEmpty()){
                    counter++;
                }
            }
            
            //amnesia.config.DebugOutput.println("counter = " + counter);
            
            sizeOfRows = counter;
            recordsTotal = sizeOfRows;
            recordsFiltered = sizeOfRows;
            in.close();
            
        }catch (IOException e){
            amnesia.config.DebugOutput.exception(e);
            amnesia.config.DebugOutput.errPrintln("Error: " + e.getMessage());
        }finally{
            Closing.quietly(br, in, fstream); // also when it failed: an open file cannot be deleted on Windows
        }
    }
    
    /**
     * Loads dataset from file to memory
     */
    
    @Override
    public String save(boolean[] checkColumns) throws DateParseException, NotFoundValueException{
        
        FileInputStream fstream = null;
        DataInputStream in = null;
        BufferedReader br = null;
        String strLine = null;
        String []temp = null;
        String []colNames = null;
        SimpleDateFormat sdf[] = new SimpleDateFormat[this.columnNames.length];
        SimpleDateFormat sdfDefault = new SimpleDateFormat("dd/MM/yyyy");
        ArrayList<String> columns = new ArrayList<String>();
        int counterSdf = 0;
        
        int counter = 0;
        int stringCount;
        if(dictionary.isEmpty() && dictHier.isEmpty()){
            amnesia.config.DebugOutput.println("Both empy load data");
            stringCount = 1;
        }
        else if(!dictionary.isEmpty() && !dictHier.isEmpty()){
            amnesia.config.DebugOutput.println("Both have values");
            if(dictionary.getMaxUsedId() > dictHier.getMaxUsedId()){
                stringCount = dictionary.getMaxUsedId()+1;
            }
            else{
                stringCount = dictHier.getMaxUsedId()+1;
            }
        }
        else if(dictionary.isEmpty()){
            amnesia.config.DebugOutput.println("Dict data empty");
            stringCount = dictHier.getMaxUsedId()+1;
        }
        else{
            amnesia.config.DebugOutput.println("Dict hier empty");
            stringCount = dictionary.getMaxUsedId()+1;
        }
        boolean FLAG = true;
        int counter1 = 0 ;
        
        try {
            fstream = new FileInputStream(inputFile);
            in = new DataInputStream(fstream);
            br = new BufferedReader(new InputStreamReader(in,StandardCharsets.UTF_8));
            
            while ((strLine = br.readLine()) != null){
//                amnesia.config.DebugOutput.println("Edw mpainei");
                //do not read the fist line
                if (FLAG == true){
                    temp = strLine.split(delimeter,-1);
                    for ( int i = 0 ; i < temp.length ; i ++){
                        if (checkColumns[i] == true){
                            temp[i] = temp[i].trim().replaceAll("\"", "").replaceAll("[\uFEFF-\uFFFF]", "").replace(".", "").replace("[","(").replace("]", ")");;
                            if (temp[i].length() > 128){
                                temp[i] = temp[i].substring(0, 128);
                            }
                            columns.add(temp[i]);
                            if(colNamesType.get(counterSdf).contains("date")){
                                sdf[counterSdf] = new SimpleDateFormat(this.formatsDate[counterSdf]);
                            }
                            counterSdf++;
                        }
                    }
                    colNames = new String[columns.size()];
                    colNames = columns.toArray(new String[0]);
                    this.setColumnNames(colNames);
                    FLAG = false;
                    amnesia.config.DebugOutput.println("Size "+sizeOfRows+ " and "+columnNames.length);
                    dataSet = new double[sizeOfRows][columnNames.length];
                }
                else if(strLine.trim().isEmpty()){
                    continue;
                }
                else{
                    temp = strLine.split(delimeter,-1);
//                    amnesia.config.DebugOutput.println("line "+strLine);
                    counter1 = 0;
                    for (int i = 0; i < temp.length ; i ++ ){
                        if (checkColumns[i] == true){
                        
                            temp[i] = temp[i].trim().replaceAll("[\uFEFF-\uFFFF]", "");
                            if ( colNamesType.get(counter1).contains("int") ){
                                if ( !temp[i].equals("") && !temp[i].equals("\"\"")){
                                    try {
                                        dataSet[counter][counter1] = Integer.parseInt(temp[i]);
                                    } catch (java.lang.NumberFormatException exc) {
                                        //ErrorWindow.showErrorWindow("Column : " + colNames[i] + " is chosen as integer and you have double values");
                                        
                                        try {
                                            dataSet[counter][counter1] = new Double(temp[i]).intValue();
                                        } catch (Exception exc1) {
                                            
    //                                        amnesia.config.DebugOutput.println("Column : " + colNames[i] + " is chosen as integer and you have double values");
                                            throw new NotFoundValueException("The column \""+colNames[i]+"\" has the type int, but \""+temp[i]+"\" is not an integer.");
                                        }
                                    }   
                                }
                                else{
                                    dataSet[counter][counter1] = 2147483646;
                                }
                            }
                            else if (colNamesType.get(counter1).contains("double")){
                                if ( !temp[i].equals("")  && !temp[i].equals("\"\"")){
//                                    amnesia.config.DebugOutput.println("double "+Double.parseDouble(temp[i]));
                                    temp[i] = temp[i].replaceAll(",", ".");
                                    try{
                                        dataSet[counter][counter1] = Double.parseDouble(temp[i]);
                                    }catch(Exception ex){
                                        throw new NotFoundValueException("The column \""+colNames[i]+"\" has the type decimal, but \""+temp[i]+"\" is not a decimal.");
                                    }
                                }
                                else{
                                    dataSet[counter][counter1] = Double.NaN;
                                }

                            }
                            else if (colNamesType.get(counter1).contains("date")){
//                                DictionaryString tempDict = dictionary.get(counter1);
                                String var = null;
//                                amnesia.config.DebugOutput.println("date= "+temp[i]+" counter= "+counter+" counter1= "+counter1+" ");
                                if ( !temp[i].equals("") && !temp[i].equals("\"\"")){
                                    var = temp[i];
//                                    var = this.timestampToDate(var);
//                                    sdf.parse(var);
//                                    amnesia.config.DebugOutput.println("Format Date "+this.columnNames[counter1]+" format "+this.formatsDates[counter1]);
                                    try{
                                        if(this.formatsDate[counter1].equals("dd/MM/yyyy")){
                                            var = sdf[counter1].parse(var) == null ? null : var;
                                        }
                                        else{
                                            Date d = sdf[counter1].parse(var);
                                            var = sdfDefault.format(d);
                                        }

                                        if(var == null){
                                            var = "NaN";
                                        }
                                    }catch(ParseException ep){
                                        throw new DateParseException(ep.getMessage()+"\nAll the dates of the column "+this.columnNames[counter1]+" must have the same format.");
                                    }
                                    
                                }
                                else {
                                    var = "NaN";
                                }

                                
                                //transform timestamp to date
                                //var = this.timestampToDate(var);
                                
                                if (var != null) {
                                    
                                //if string is not present in the dictionary
                                    if (!dictionary.containsString(var) && !this.dictHier.containsString(var)){
                                        if(var.equals("NaN")){
                                            dictionary.putIdToString(2147483646, var);
                                            dictionary.putStringToId(var,2147483646);
//                                        dictionary.put(counter1, tempDict);
                                            dataSet[counter][counter1] = 2147483646.0;
                                        }
                                        else{
                                            dictionary.putIdToString(stringCount, var);
                                            dictionary.putStringToId(var,stringCount);
    //                                        dictionary.put(counter1, tempDict);
                                            dataSet[counter][counter1] = stringCount;
                                            stringCount++;
                                        }
                                    }
                                    else{
                                        //if string is present in the dictionary, get its id
                                        if(dictionary.containsString(var)){
                                            int stringId = dictionary.getStringToId(var);
                                            dataSet[counter][counter1] = stringId;
                                        }
                                        else{
                                            int stringId = this.dictHier.getStringToId(var);
                                            dataSet[counter][counter1] = stringId;
                                        }
                                    }
                                }
                            }
                            else{
//                                DictionaryString tempDict = dictionary.get(counter1);
                                String var = null;

                                if ( !temp[i].equals("") && !temp[i].equals("\"\"")){
                                    var = temp[i];
                                }
                                else {
                                    var = "NaN";
                                }
                                
                                
//                                if(var.equals("A0")){
//                                    amnesia.config.DebugOutput.println("Yparxei sto dataset "+var+"sth grammh "+counter);
//                                }
//                                if(var.equals("V402XXD")){
//                                    amnesia.config.DebugOutput.println("V402XXD "+dictionary.getStringToId(var)+dictionary.getStringToId("V402XXD")+dictionary.containsString(var)+dictionary.containsString("V402XXD"));
//                                    amnesia.config.DebugOutput.println("Data dict");
//                                    for (Object objectName : dictionary.idToString.keySet()) {
//                                        amnesia.config.DebugOutput.print(objectName+" : ");
//                                        amnesia.config.DebugOutput.println(dictionary.idToString.get(objectName));
//                                    }
//                                }
                                //if string is not present in the dictionary
                                if (!dictionary.containsString(var) && !this.dictHier.containsString(var)){
                                     if(var.equals("NaN")){
                                        dictionary.putIdToString(2147483646, var);
                                        dictionary.putStringToId(var,2147483646);
//                                        dictionary.put(counter1, tempDict);
                                        dataSet[counter][counter1] = 2147483646.0;
                                    }
                                    else{
                                        dictionary.putIdToString(stringCount, var);
                                        dictionary.putStringToId(var,stringCount);
    //                                    dictionary.put(counter1, tempDict);
                                        dataSet[counter][counter1] = stringCount;
                                        stringCount++;
                                    }
                                }
                                else{
                                    //if string is present in the dictionary, get its id
                                    if(dictionary.containsString(var)){
                                        int stringId = dictionary.getStringToId(var);
                                        dataSet[counter][counter1] = stringId;
                                    }
                                    else{
                                        int stringId = this.dictHier.getStringToId(var);
                                        dataSet[counter][counter1] = stringId;
                                    }
                                    
                                }
                                
                                if(!var.equals("NaN")){
                                    if(this.biggerSample.get(counter1) == null){
                                        this.biggerSample.put(counter1, var);
                                    }
                                    else if(this.biggerSample.get(counter1).length() < var.length()){
                                        this.biggerSample.put(counter1, var);
                                    }
                                }
//                                amnesia.config.DebugOutput.println("String value "+var+" id "+dataSet[counter][counter1]+" row "+counter+"col "+counter1);
                            }
                            counter1++;
                        }
                    }
                    counter++;
                }
            }
            
            in.close();
            
            amnesia.config.DebugOutput.println("size row = " + dataSet.length + "\tsize column = " + dataSet[0].length);
            
            /*for ( int  i = 0; i < dataSet.length ; i ++){
                for ( int j=0; j < dataSet[i].length ; j ++ ){
                    amnesia.config.DebugOutput.print("data = " + dataSet[i][j]);
                }
                amnesia.config.DebugOutput.println();
            }*/
            
            
        }catch(DateParseException de){
            throw new DateParseException(de);
        }
        catch(NotFoundValueException ne){
            throw new NotFoundValueException(ne.getMessage());
        }
        catch(Exception e){//Catch exception if any
            amnesia.config.DebugOutput.exception(e);
            amnesia.config.DebugOutput.errPrintln("Error: " + e.getMessage());
            return null;
        }finally{
            Closing.quietly(br, in, fstream); // also when it failed: an open file cannot be deleted on Windows
        }
        return "OK";
    }
    
    
    /**
     * Reads dataset from file (preprocessing and load)
     */
    @Override
    public String readDataset(String[] columnTypes, boolean[] checkColumns) throws LimitException, DateParseException, NotFoundValueException {
        SaveClmnsAndTypeOfVar(columnTypes,checkColumns);
        preprocessing();
        String result = save(checkColumns);
        return result;
        
    }
    
    /**
     * Gets dictionary for the specified column
     * @param column the number of the column
     * @return the dictionary for the column
     */
//    @Override
//    public DictionaryString getDictionary(Integer column){
//        return this.dictionary.get(column);
//    }
    
    
    /**
     * Gets column names
     * @return a map with the column names by position
     */
    @Override
    public Map<Integer, String> getColNamesPosition() {
//        if(counterNamesPosition==0){
//            amnesia.config.DebugOutput.println("colNamesPosition TXT");
//            for (Map.Entry<Integer, String> entry : colNamesPosition.entrySet()) {
//                amnesia.config.DebugOutput.println(entry.getKey() + ":" + entry.getValue().toString());
//            }
//            counterNamesPosition++;
//        }
        return colNamesPosition;
    }
    
    /**
     * Gets all dictionaries
     * @return a map with with the column dictionaries by position
     */
    @Override
    public DictionaryString getDictionary() {
        return dictionary;
    }
    
    /**
     * Finds the column number of the column name specified
     * @param column the column name to search for
     * @return the column number of the given column
     */
    @Override
    @JsonIgnore
    public int getColumnByName(String column){
        for(Integer i : this.colNamesPosition.keySet()){
            if(this.colNamesPosition.get(i).equals(column)){
                return i;
            }
        }
        return -1;
    }
    

    
    @Override
    public void computeInformationLossMetrics(Object[][] anonymizedTable, int[] qids, Map<Integer, Hierarchy> hierarchies, Map<Integer, Set<String>> suppressedValues) {
        double ncp = 0;
        double total = 0;
        int allNodes = 0;
        int suppressedRows = 0;
        Map<Integer,Integer> globalLeaves = new HashMap();
        Map<Integer,Map<Object,Integer>> innerLeaves = new HashMap();
        try {
            Object[] rowQIs = null;
            if(suppressedValues != null){
                rowQIs = new Object[qids.length];
            }
            
            for (int row = 0; row < anonymizedTable.length; row++){
                if(suppressedValues != null){


                    //get qids of this row
                    for(int i=0; i<qids.length; i++){
                        rowQIs[i] = anonymizedTable[row][qids[i]];
                    }


                    //check if row is suppressed
                    if(isSuppressed(rowQIs, qids, suppressedValues)){
                        suppressedRows++;
                        continue;
                    }
                }
                
                for(int column = 0; column < anonymizedTable[0].length; column++){
                    if(hierarchies.containsKey(column) && !anonymizedTable[row][column].equals("(null)")){
                        Hierarchy h = hierarchies.get(column);
                        
                        if(this.colNamesType.get(column).equals("int")){
                            if(h.getHierarchyType().contains("range")){
                                if(anonymizedTable[row][column] instanceof String && ((String)anonymizedTable[row][column]).contains("-")){
                                    RangeDouble rd =  new RangeDouble((double)Integer.parseInt(((String)anonymizedTable[row][column]).split("-")[0]),(double)Integer.parseInt(((String)anonymizedTable[row][column]).split("-")[1]));
                                    Double globalRange = ((RangeDouble) h.getRoot()).upperBound-((RangeDouble) h.getRoot()).lowerBound;
                                    ncp += ((rd.upperBound-rd.lowerBound)/globalRange)/hierarchies.size();
                                    total += (h.getHeight()-h.getLevel(rd))/((double)h.getHeight())/hierarchies.size();
                                }
                            }
                            else{
                                int leafAnonymized = -1;
                                if(innerLeaves.containsKey(column)){
                                    if(innerLeaves.get(column).containsKey(anonymizedTable[row][column])){
                                        leafAnonymized = innerLeaves.get(column).get(anonymizedTable[row][column]);
                                    }
                                    else{
                                        leafAnonymized = h.findAllChildren(((Integer)anonymizedTable[row][column]).doubleValue(), 0,true);
                                        innerLeaves.get(column).put(anonymizedTable[row][column], leafAnonymized);
                                    }
                                }
                                else{
                                    innerLeaves.put(column, new HashMap());
                                    leafAnonymized = h.findAllChildren(((Integer)anonymizedTable[row][column]).doubleValue(), 0,true);
                                    innerLeaves.get(column).put(anonymizedTable[row][column], leafAnonymized);
                                }
                                if(leafAnonymized == 1){
                                    continue;
                                }
                                
                                int allLeaves;
                                if(globalLeaves.containsKey(column)){
                                    allLeaves = globalLeaves.get(column);
                                }
                                else{
                                   allLeaves = h.findAllChildren(h.getRoot(), 0,true);
                                   globalLeaves.put(column, allLeaves);
                                }
//                                int allLeaves = h.findAllChildren(h.getRoot(), 0,true);
                                
                                ncp += (leafAnonymized/((double)allLeaves))/hierarchies.size();
                                
                                total += h.getLevel(((Integer)anonymizedTable[row][column]).doubleValue())/((double)h.getHeight()-1)/hierarchies.size();
                                
                            }
                        }
                        else if(this.colNamesType.get(column).equals("double")){
                            if(h.getHierarchyType().contains("range")){
                                if(anonymizedTable[row][column] instanceof String && ((String)anonymizedTable[row][column]).contains("-")){
                                    RangeDouble rd =  new RangeDouble(Double.parseDouble(((String)anonymizedTable[row][column]).split("-")[0]),Double.parseDouble(((String)anonymizedTable[row][column]).split("-")[1]));
                                    Double globalRange = ((RangeDouble) h.getRoot()).upperBound-((RangeDouble) h.getRoot()).lowerBound;
                                    ncp += ((rd.upperBound-rd.lowerBound)/globalRange)/hierarchies.size();
                                    total += (h.getHeight()-h.getLevel(rd))/((double)h.getHeight())/hierarchies.size();
                                }
                            }
                            else{
                                int leafAnonymized = -1;
                                if(innerLeaves.containsKey(column)){
                                    if(innerLeaves.get(column).containsKey(anonymizedTable[row][column])){
                                        leafAnonymized = innerLeaves.get(column).get(anonymizedTable[row][column]);
                                    }
                                    else{
                                        leafAnonymized = h.findAllChildren(((Integer)anonymizedTable[row][column]).doubleValue(), 0,true);
                                        innerLeaves.get(column).put(anonymizedTable[row][column], leafAnonymized);
                                    }
                                }
                                else{
                                    innerLeaves.put(column, new HashMap());
                                    leafAnonymized = h.findAllChildren(((Integer)anonymizedTable[row][column]).doubleValue(), 0,true);
                                    innerLeaves.get(column).put(anonymizedTable[row][column], leafAnonymized);
                                }
                                if(leafAnonymized == 1){
                                    continue;
                                }
                                int allLeaves;
                                if(globalLeaves.containsKey(column)){
                                    allLeaves = globalLeaves.get(column);
                                }
                                else{
                                   allLeaves = h.findAllChildren(h.getRoot(), 0,true);
                                   globalLeaves.put(column, allLeaves);
                                }
                                
                                ncp += (leafAnonymized/((double)allLeaves))/hierarchies.size();  
                                total += h.getLevel(((Double)anonymizedTable[row][column]).doubleValue())/((double)h.getHeight()-1)/hierarchies.size();
                            }
                            
                        }
                        else if(this.colNamesType.get(column).equals("date")){
                            long startDate,endDate;
                            if(anonymizedTable[row][column] instanceof RangeDate){
                                startDate = ((RangeDate) anonymizedTable[row][column]).lowerBound.getTime();
                                endDate = ((RangeDate) anonymizedTable[row][column]).upperBound.getTime();
                            }
                            else if(anonymizedTable[row][column] instanceof String && ((String)anonymizedTable[row][column]).contains("-")){
                                startDate = ((HierarchyImplRangesDate) h).getDateFromString(((String)anonymizedTable[row][column]).split("-")[0],true).getTime();
                                endDate = ((HierarchyImplRangesDate) h).getDateFromString(((String)anonymizedTable[row][column]).split("-")[1],false).getTime();
                            }
                            else{
                                continue;
                            }
                            
                            Long globalRangeTime = ((RangeDate)h.getRoot()).upperBound.getTime()-((RangeDate)h.getRoot()).lowerBound.getTime();
                            ncp += (((double)(endDate-startDate))/globalRangeTime)/hierarchies.size();
                            total += (h.getHeight()-h.getLevel(new RangeDate(new Date(startDate),new Date(endDate))))/((double)h.getHeight())/hierarchies.size();
                            
                        }
                        else{
                            if(anonymizedTable[row][column] instanceof String){
                                String anonymizedValue = (String) anonymizedTable[row][column];
                                Integer anonymizedId = this.getDictionary().getStringToId().get(anonymizedValue);
                                if(anonymizedId == null){
                                    anonymizedId = HierarchyImplString.getWholeDictionary().getStringToId().get(anonymizedValue);
                                }
                                int leafAnonymized = -1;
                                if(innerLeaves.containsKey(column)){
                                    if(innerLeaves.get(column).containsKey(anonymizedTable[row][column])){
                                        leafAnonymized = innerLeaves.get(column).get(anonymizedTable[row][column]);
                                    }
                                    else{
                                        leafAnonymized = h.findAllChildren(anonymizedId.doubleValue(), 0,true);
                                        innerLeaves.get(column).put(anonymizedTable[row][column], leafAnonymized);
                                    }
                                }
                                else{
                                    innerLeaves.put(column, new HashMap());
                                    leafAnonymized = h.findAllChildren(anonymizedId.doubleValue(), 0,true);
                                    innerLeaves.get(column).put(anonymizedTable[row][column], leafAnonymized);
                                }
                                
                                if(leafAnonymized == 1){
                                    continue;
                                }
                                int allLeaves;
                                if(globalLeaves.containsKey(column)){
                                    allLeaves = globalLeaves.get(column);
                                }
                                else{
                                   allLeaves = h.findAllChildren(h.getRoot(), 0,true);
                                   globalLeaves.put(column, allLeaves);
                                }
                                
                                allNodes += leafAnonymized;
                                
                                ncp += (leafAnonymized/((double)allLeaves))/hierarchies.size();
                                total += h.getLevel(anonymizedId.doubleValue())/((double)h.getHeight()-1)/hierarchies.size();
                                
//                                amnesia.config.DebugOutput.println("leafAnonymized "+leafAnonymized+" all "+allLeaves);
                            }
                        }
                        
                    }
                }
                
//                ncp = ncp/hierarchies.size();
                
            }
            amnesia.config.DebugOutput.println("Withput Suppressed Rows NCP" + ncp/this.recordsTotal);
            amnesia.config.DebugOutput.println("Withput Suppressed Rows Total" + total/this.recordsTotal);
            ncp = ncp/(this.recordsTotal-suppressedRows);
            total = total/(this.recordsTotal-suppressedRows);
            amnesia.config.DebugOutput.println("SuppressedRows "+suppressedRows);
            
            this.informationLoss.put("NCP", ncp);
            this.informationLoss.put("Total", total);
            
            
        }catch (Exception e) {
            amnesia.config.DebugOutput.errPrintln("Error in computeInformationLossMetrics function for TXTData: "+e.getMessage());
            amnesia.config.DebugOutput.exception(e);
        }
    }
    
    
    @Override
    public void export(String file, Object [][] initialTable, Object[][] anonymizedTable,
            int[] qids, Map<Integer, Hierarchy> hierarchies, Map<Integer, Set<String>> suppressedValues) {
        
        amnesia.config.DebugOutput.println("Export in data...");
        PrintWriter writer = null;
        
        Object[][] temp = null;
        if ( initialTable != null ){
            amnesia.config.DebugOutput.println("initial table");
            temp = initialTable;
        }
        else{
            amnesia.config.DebugOutput.println("anonymized table");
            temp = anonymizedTable;
        }
        
        try {
            
            writer = new PrintWriter( file, "UTF-8");
                
                boolean FLAG = false;
                
                for(int i = 0 ; i < temp[0].length ; i ++){
                    if (FLAG == false){
                        writer.print(columnNames[i]);
                        FLAG = true;
                    }
                    else{
                        writer.print(","+columnNames[i]);
                    }
                    
                }
                writer.println();
                
                Object[] rowQIs = null;
                if(suppressedValues != null){
                    rowQIs = new Object[qids.length];
                }
                
                Random rand = new Random();
                List<Integer> randomNumbers = rand.ints(0,temp.length).distinct().limit(temp.length).boxed().collect(Collectors.toList());
                this.randomizedMap = new HashMap();
                //write table data
                for (int row = 0; row < temp.length; row++){
                    int randomIndexToSwap = randomNumbers.get(row);
                    if(this.randomizedMap.containsKey(row)){
                        amnesia.config.DebugOutput.println("Problem with "+row);
                    }
                    this.randomizedMap.put(row,randomIndexToSwap);
                    //if suppressed values exist
                    if(suppressedValues != null){
                        
                        
                        //get qids of this row
                        for(int i=0; i<qids.length; i++){
                            rowQIs[i] = temp[randomIndexToSwap][qids[i]];
                        }
                        
                        
                        //check if row is suppressed
                        if(isSuppressed(rowQIs, qids, suppressedValues)){
                            continue;
                        }
                    }
                    //write row to file
                    for(int column = 0; column < temp[0].length; column++){
                        Object value = temp[randomIndexToSwap][column];
                        if(value instanceof RangeDouble){
                            if ( colNamesType.get(column).equals("double")){
                                writer.print(((RangeDouble)value).lowerBound + "-");
                                writer.print(((RangeDouble)value).upperBound);
                            }
                            else{
                                writer.print((((RangeDouble)value).lowerBound).intValue() + "-");
                                writer.print((((RangeDouble)value).upperBound).intValue());
                            }
                        }
                        else{
                            if (!value.equals("(null)")){
                                writer.print(value);
                            }
                            else{
                                writer.print("");
                            }
                            
                            
                        }
                        
                        if(column != temp[randomIndexToSwap].length-1){
                            writer.print(",");
                        }
                    }
                    writer.println();
                }
        } catch (FileNotFoundException | UnsupportedEncodingException ex) {
            //Logger.getLogger(AnonymizedDatasetPanel.class.getName()).log(Level.SEVERE, null, ex);
        }
        finally{
            if(writer != null){
                writer.close();
            }
        }
        
        amnesia.config.DebugOutput.println("done");
        
    }
    
    private boolean isSuppressed(Object[] data, int[] qids, Map<Integer, Set<String>> suppressedValues){
        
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
    
    @Override
    @JsonIgnore
    public String getColumnByPosition(Integer columnIndex) {
        return this.colNamesPosition.get(columnIndex);
    }
    
    @Override
    public void SaveClmnsAndTypeOfVar(String[] columnTypes, boolean[] checkColumns) {
        FileInputStream fstream = null;
        DataInputStream in = null;
        BufferedReader br = null;
        String strLine = null;
        String []temp = null;
        String []colNames = null;
        String [] newFormatDate = null;
        
        boolean FLAG = true;
        boolean removedColumn = false;
        
        try {
            fstream = new FileInputStream(inputFile);
            in = new DataInputStream(fstream);
            br = new BufferedReader(new InputStreamReader(in,StandardCharsets.UTF_8));
            int counter = 0 ;
            
            while ((strLine = br.readLine()) != null)   {
                
                //save column names
                if (FLAG == true){
                    colNames = strLine.split(delimeter,-1);
                    for ( int i = 0 ; i < colNames.length ; i ++){
                        if ( checkColumns[i] == true){
                            colNamesType.put(counter,null);
                            colNames[i] = colNames[i].trim().replaceAll("\"", "").replaceAll("[\uFEFF-\uFFFF]", "").replace(".", "").replace("[","(").replace("]", ")");
                            if (colNames[i].length() > 128){
                                colNames[i] = colNames[i].substring(0, 128);
                            }
                            colNamesPosition.put(counter,colNames[i]);
                            counter++;
                        }
                    }
                    
                    if(counter != columnNames.length){
                        newFormatDate = new String[counter];
                        removedColumn = true;
                    }
                    FLAG = false;
                }
            }
            
            counter = 0 ;
            //save column types
//            amnesia.config.DebugOutput.println("Column Types from user "+Arrays.toString(columnTypes));
            for ( int i = 0 ; i < columnTypes.length ; i ++ ){
                //amnesia.config.DebugOutput.println("columnnnnnnnnnnnnnn = " + colNamesType.size());
                if ( checkColumns[i] == true){
                    if (columnTypes[i].equals("int")){
                        colNamesType.put(counter, "int");
                    }
                    else if (columnTypes[i].equals("double")){
                        colNamesType.put(counter, "double");
                    }
                    else if (columnTypes[i].equals("date")){
                        colNamesType.put(counter, "date");
                        if(removedColumn){
                            newFormatDate[counter] = this.formatsDate[i]; 
                        }
//                        dictionary.put(counter, new DictionaryString());
                    }
                    else{
                        colNamesType.put(counter, "string");
//                        dictionary.put(counter, new DictionaryString());
                    }
                    
                    counter++;
                }
            }
            
            if(counter!=columnTypes.length){
                this.columnNames =  colNamesPosition.values().toArray(new String[this.colNamesPosition.size()]);
                this.formatsDate = newFormatDate;
            }
            sizeOfCol = columnNames.length;
            amnesia.config.DebugOutput.println("new Names "+Arrays.toString(this.columnNames));
            in.close();
        }catch (Exception e){
            amnesia.config.DebugOutput.errPrintln("Error: " + e.getMessage());
        }finally{
            Closing.quietly(br, in, fstream); // also when it failed: an open file cannot be deleted on Windows
        }
    }
    

    @JsonView(View.SmallDataSet.class)
    @Override
    public String findColumnTypes() {
        FileInputStream fstream = null;
        DataInputStream in = null;
        BufferedReader br = null;
        String strLine = null;
        String []temp = null;
        boolean FLAG = true;
        boolean FLAG2 = true;
        int counter = 0;
        
        try {
            fstream = new FileInputStream(inputFile);
            in = new DataInputStream(fstream);
            br = new BufferedReader(new InputStreamReader(in,StandardCharsets.UTF_8));
            while ((strLine = br.readLine()) != null)   {
                //escape first row
                if (FLAG == true){
                    temp = strLine.split(delimeter,-1);
                    columnNames = new String[temp.length];
                    smallDataSet = new String[6][temp.length];
                    this.formatsDate = new String[temp.length];
                    for ( int i = 0 ; i < temp.length ; i ++){
                        temp[i] = temp[i].trim().replaceAll("\"", "").replace(".", "").replaceAll("[\uFEFF-\uFFFF]", "").replace("[","(").replace("]", ")");;
                        if (temp[i].length() > 128){
                            columnNames[i] = temp[i].substring(0, 128);
                        }
                        else{
                            columnNames[i] = temp[i];
                        }
                    }
                    FLAG = false;
                    
                    
                }
                else if(strLine.trim().isEmpty()){
                    continue;
                }
                //save column types
                else{
                    temp = strLine.split(delimeter,-1);
                    amnesia.config.DebugOutput.println("strLine = " + strLine);
                    /*for ( int i = 0 ; i < temp.length ; i ++){
                        amnesia.config.DebugOutput.println("tempp =" + temp[i]);
                    }*/
                    
                    //amnesia.config.DebugOutput.println("temp len = " + temp.length + " \tcolumnNames len =" + columnNames.length);
                    
                    if( temp.length != columnNames.length){
                        amnesia.config.DebugOutput.println("columnNames = " + columnNames.length +"\t temp = " + temp.length );
                        //ErrorWindow.showErrorWindow("Parse problem.Different size between title row and data row");
                        this.errorMessage = "1";//"Parse problem.Different size between title row and data row"
                        amnesia.config.DebugOutput.println("Parse problem.Different size between title row and data row");
                        return errorMessage;
                    }
                    
                    if (FLAG2 == true){
                        for ( int i = 0 ; i < temp.length ; i ++ ){
                            counter = 0;
                            temp[i] = temp[i].trim().replaceAll("[\uFEFF-\uFFFF]", "");;
                            if ( !temp[i].equals("")){
                                if (chVar.isInt(temp[i])){
                                    smallDataSet[counter][i] = "int";
                                }
                                else if (chVar.isDouble(temp[i])){
                                    smallDataSet[counter][i] = "double";
                                }
                                else if(chVar.isDate(temp[i])){
                                    smallDataSet[counter][i] = "date";
                                    this.formatsDate[i] = chVar.lastFormat;
                                }
                                else{  
                                    smallDataSet[counter][i] = "string";
                                }
                            }
                            
                            smallDataSet[++counter][i] = temp[i];
                        }
                        FLAG2 = false;
                    }
                    //check for the next 6 records for the types
                    else if ( counter < 6 ){
                        
                        for ( int i = 0 ; i < temp.length ; i ++ ){
                            temp[i] = temp[i].trim().replaceAll("[\uFEFF-\uFFFF]", "");;
                            smallDataSet[counter][i] = temp[i];
                              
                            
                            if ( !temp[i].equals("")){
                                if ( smallDataSet[0][i] != null ){
                                    if (smallDataSet[0][i].equals("int")){
                                        if (!chVar.isInt(temp[i])){
                                            if (chVar.isDouble(temp[i])){
                                                smallDataSet[0][i] = "double";
                                            }
                                            else {
                                                smallDataSet[0][i] = "string";
                                            }
                                        }
                                    }
                                    else if(smallDataSet[0][i].equals("double")){
                                        if (!chVar.isInt(temp[i]) && !chVar.isDouble(temp[i])){
                                            smallDataSet[0][i] = "string";
                                        }
                                    }
                                }
                                else{
                                    if (chVar.isInt(temp[i])){
                                        smallDataSet[0][i] = "int";
                                    }
                                    else if (chVar.isDouble(temp[i])){
                                        smallDataSet[0][i] = "double";
                                    }
                                    else if(chVar.isDate(temp[i])){
                                        smallDataSet[0][i] ="date";
                                        this.formatsDate[i] = chVar.lastFormat;
                                    }
                                    else{  
                                        smallDataSet[0][i] = "string";
                                    }
                                }
                            }
                        }
                        counter ++;
                    }
                    //if record has no type, then put string
                    else{
                       
                        for (int i = 0 ; i < smallDataSet[0].length ; i ++ ){
                            if ( smallDataSet[0][i] == null){
                                smallDataSet[0][i]= "string";
                            }
                        }
                        
                        break;
                    }
                }
            }
            in.close();
        }catch (Exception e){
            amnesia.config.DebugOutput.errPrintln("Error: " + e.getMessage());
        }finally{
            Closing.quietly(br, in, fstream); // also when it failed: an open file cannot be deleted on Windows
        }
        
        
        return "Ok";
    }
    
    @Override
    public String[][] getSmallDataSet() {
        return smallDataSet;
    }   
    
    
    
    @Override
    public ArrayList<LinkedHashMap> getPage(int start,int length){
        data = new ArrayList<LinkedHashMap>();
        int counter = 0 ;
        
        LinkedHashMap linkedHashTemp = null;
        int max;
        
        if ( start + length <= sizeOfRows ){
            max = start + length;
        }
        else{
            max = sizeOfRows;
        }
        
        
        /*for ( int i = 0 ; i < dataSet.length ; i ++){
            for ( int j = 0 ; j < dataSet[i].length ; j ++){
                amnesia.config.DebugOutput.print(dataSet[i][j] +"," );
            }
            amnesia.config.DebugOutput.println();
        }
        amnesia.config.DebugOutput.println("Dictionary");
        Dictionary d;
        for (Map.Entry<Integer,Dictionary> entry : dictionary.entrySet()) {
            amnesia.config.DebugOutput.println(entry.getKey()+" : "+entry.getValue());
            d = entry.getValue();
            amnesia.config.DebugOutput.println("\\\\\\");
            for (Map.Entry<Integer,String> entry1 : d.getIdToString().entrySet()) {
                amnesia.config.DebugOutput.println(entry1.getKey()+" : "+entry1.getValue());
                
            }
            amnesia.config.DebugOutput.println("End");
        }*/
                

        for ( int i = start ; i < max ; i ++){
            linkedHashTemp = new LinkedHashMap<>();
            for (int j = 0 ; j < colNamesType.size() ; j ++){
//                amnesia.config.DebugOutput.println(" row "+i+" col "+j+" type "+colNamesType.get(j));
                if (colNamesType.get(j).equals("double")){
                    if (Double.isNaN(dataSet[i][j])){
                        linkedHashTemp.put(columnNames[j],"");
                    }
                    else{
//                        amnesia.config.DebugOutput.println("double "+dataSet[i][j]);
                        Object a = dataSet[i][j];
                        linkedHashTemp.put(columnNames[j], dataSet[i][j]);
                    }
                }
                else if (colNamesType.get(j).equals("int")){
                    if (dataSet[i][j] == 2147483646.0){
                        linkedHashTemp.put(columnNames[j],"");
                    }
                    else{
                        linkedHashTemp.put(columnNames[j], Integer.toString((int)dataSet[i][j])+"");
                    }
                }
                else{
//                    amnesia.config.DebugOutput.println("Value "+dataSet[i][j]+" row "+i+" col "+j+" type "+colNamesType.get(j));
                    String str = dictionary.getIdToString((int)dataSet[i][j]);
                    if(str == null){
                        str = this.dictHier.getIdToString((int)dataSet[i][j]);
                    }
//                    DictionaryString dict = dictionary.get(j);
//                    String str = dict.getIdToString((int)dataSet[i][j]);

                    if (str.equals("NaN")){
                        linkedHashTemp.put(columnNames[j],"");
                    }
                    else{
                        linkedHashTemp.put(columnNames[j], str);
                    }
                }
            }
            data.add(linkedHashTemp);
            counter ++;
            
        }
        
        
        
        
        recordsTotal = sizeOfRows;
        recordsFiltered = sizeOfRows;
        

        
        
        return data;
        
    }
    
    @JsonView(View.SmallDataSet.class)
    @Override
    public String[][] getTypesOfVariables(String [][]smallDataSet) {
        this.smallDataSet = smallDataSet;
        String []str = null;
        String []columnTypes = null;
        typeArr = new String[smallDataSet[0].length][];
    
        for ( int i = 0 ; i < 1 ; i ++){
            columnTypes = new String[smallDataSet[i].length];
            for ( int j = 0 ; j < smallDataSet[i].length ; j ++ ){
                if ( smallDataSet[i][j] != null ){
                    if (smallDataSet[i][j].equals("string")){
                        str = new String[1];
                        str[0] = "string";
                        columnTypes[j] = "string";
                    }
                    else if (smallDataSet[i][j].equals("int")){
                        str = new String[3];
                        str[0] = "int";
                        str[1] = "string";
                        str[2] = "double";
                        columnTypes[j] = "int";
                    }
                    else if (smallDataSet[i][j].equals("date")){
                        str = new String[2];
                        str[0] = "date";
                        str[1] = "string";
                        columnTypes[j] = "date";
                    }
                    else {
                        str = new String[2];
                        str[0] = "double";
                        str[1] = "string";
                        columnTypes[j] = "double";

                    }
                }
                else{
                    str = new String[4];
                    str[0] = "string";
                    str[1] = "int";
                    str[2] = "double";
                    str[3] = "date";
                    columnTypes[j] = "string";
                }
                typeArr[j] = str;
            }
            
        
        }

        return typeArr;
    }

    public String[][] getTypeArr() {
        return typeArr;
    }


    public String[] getColumnNames() {
        return columnNames;
    }

    public void setColumnNames(String[] columnNames) {
        this.columnNames = columnNames;
    }

    
    
    public int getRecordsTotal() {
        return recordsTotal;
    }
    
    
    public static String timestampToDate( String tmstmp){
      String [] temp = null;
        if ( tmstmp != null ) {
           for (String parse : formats) {
                SimpleDateFormat sdf = new SimpleDateFormat(parse);
                //amnesia.config.DebugOutput.println("edwwwwwww = ");
                try {
                    Date d1 = sdf.parse(tmstmp);
                    if (sdf.parse(tmstmp) != null){
                        if ( parse.equals("yyyy/MM/dd")){
                            if ( tmstmp.contains("/")){// den mporei na dei to dd/MM/yyyy giati prwta vlepei to yyyy//MM/dd
                                temp = tmstmp.split("/");
                                if (temp[0].length() <= 2){
                                    return tmstmp;
                                }
                                else{
//                                    amnesia.config.DebugOutput.println("parse = " + parse);
                                    //amnesia.config.DebugOutput.println("date111111" );
                                    SimpleDateFormat sf = new SimpleDateFormat("dd/MM/yyyy");

                                    //Date date = sf.parse(tmstmp); 
                                    //amnesia.config.DebugOutput.println("date = " + date );
//                                    amnesia.config.DebugOutput.println("return = " +sf.format(d1));
                                    //amnesia.config.DebugOutput.println(date.);
                                    tmstmp = null;
                                    tmstmp = sf.format(d1);
                                    return tmstmp;
                                }
                            } 
                        }
                        else{
//                            amnesia.config.DebugOutput.println("parse = " + parse);
                            //amnesia.config.DebugOutput.println("date111111" );
                            SimpleDateFormat sf = new SimpleDateFormat("dd/MM/yyyy");

                            //Date date = sf.parse(tmstmp); 
                            //amnesia.config.DebugOutput.println("date = " + date );
//                            amnesia.config.DebugOutput.println("return = " +sf.format(d1));
                            //amnesia.config.DebugOutput.println(date.);
                            tmstmp = null;
                            tmstmp = sf.format(d1);
                            return tmstmp;
                        }                        
                    }
 
                    //amnesia.config.DebugOutput.println("Printing the value of " + parse);
                } catch (ParseException e) {

                }
            }
        }
        
        return null;
    }

    @Override
    public void exportOriginalData() {
//        throw new UnsupportedOperationException("Not supported yet."); //To change body of generated methods, choose Tools | Templates.
        String path = this.inputFile.substring(0, this.inputFile.lastIndexOf(File.separator));
        amnesia.config.DebugOutput.println("Source path "+path);
        String mapFile = path + File.separator + "map.txt";
        try (PrintWriter writer = new PrintWriter(this.inputFile, "UTF-8")) {
            writer.print("Row ID");
            for(int i = 0 ; i < columnNames.length ; i ++){
                writer.print(","+columnNames[i]);
            }
            writer.println();
            Random rand = new Random();
            List<Integer> randomNumbers = rand.ints(0, this.sizeOfRows).distinct().limit(this.sizeOfRows).boxed().collect(Collectors.toList());
            this.randomizedMap = new HashMap();
            
            for(int i=0; i<this.sizeOfRows; i++){
                int randomIndexToSwap = randomNumbers.get(i);
                if(this.randomizedMap.containsKey(randomIndexToSwap)){
                    amnesia.config.DebugOutput.println("Problem with "+randomIndexToSwap);
                }
                this.randomizedMap.put(i, randomIndexToSwap);
                writer.print((i+1)+",");
//                amnesia.config.DebugOutput.println("Export "+randomIndexToSwap+" -> Original "+i);
                for(int j=0; j<this.sizeOfCol; j++){
                    if (colNamesType.get(j).equals("double")){
                        if (Double.isNaN(dataSet[randomIndexToSwap][j])){
                            writer.print("");
                        }
                        else{
                            Object a = dataSet[randomIndexToSwap][j];
                            writer.print( dataSet[randomIndexToSwap][j]);
                        }
                    }
                    else if (colNamesType.get(j).equals("int")){
                        if (dataSet[randomIndexToSwap][j] == 2147483646.0){
                            writer.print("");
                        }
                        else{
                            writer.print( Integer.toString((int)dataSet[randomIndexToSwap][j])+"");
                        }
                    }
                    else{
                        String str = dictionary.getIdToString((int)dataSet[randomIndexToSwap][j]);
                        if(str == null){
                            str = this.dictHier.getIdToString((int)dataSet[randomIndexToSwap][j]);
                        }
    //                    DictionaryString dict = dictionary.get(j);
    //                    String str = dict.getIdToString((int)dataSet[i][j]);

                        if (str.equals("NaN")){
                            writer.print("");
                        }
                        else{
                            writer.print(str);
                        }
                    }
                    
                    if(j!=this.sizeOfCol-1){
                        writer.print(",");
                    }
                }
                writer.println();
            }
            
            amnesia.config.DebugOutput.println("Size of map "+this.randomizedMap.size());
            
            writer.flush();
            writer.close();
            
        }catch(FileNotFoundException | UnsupportedEncodingException ex) {
            amnesia.config.DebugOutput.println("mexssage "+ex.getMessage());
        }
        
        File m = new File(mapFile);
        File z = new File(path+File.separator+"anonymized_files.zip");
        try {
            amnesia.config.DebugOutput.println("map file "+mapFile);
            m.createNewFile();
            z.createNewFile();
        } catch (IOException ex) {
            amnesia.config.DebugOutput.exception(ex);
            amnesia.config.DebugOutput.println("mexssage create map"+ex.getMessage());
            amnesia.config.DebugOutput.exception(ex);
        }
        
        try(PrintWriter writer = new PrintWriter(mapFile, "UTF-8")){
            writer.print("Export row ID -> Original row");
            writer.println();
            for(int i=0; i<this.sizeOfRows; i++){
                writer.print((i+1)+" -> "+(this.randomizedMap.get(i)+1));
                writer.println();
            }
            writer.flush();
            writer.close();
        }catch(FileNotFoundException | UnsupportedEncodingException ex) {
            amnesia.config.DebugOutput.exception(ex);
            amnesia.config.DebugOutput.println("mexssage map"+ex.getMessage());
        }
        
        try {
            FileInputStream in1 = new FileInputStream(this.inputFile);
            FileInputStream in2 = new FileInputStream(mapFile);
            ZipOutputStream out = new ZipOutputStream(new FileOutputStream(path+File.separator+"anonymized_files.zip"));
            
            out.putNextEntry(new ZipEntry(this.inputFile.substring(this.inputFile.lastIndexOf(File.separator)+1))); 

            byte[] b = new byte[2048];
            int count;

            while ((count = in1.read(b)) > 0) {
                out.write(b, 0, count);
            }
            in1.close();
            out.closeEntry();
            out.putNextEntry(new ZipEntry("map.txt"));
            count=0;
            b = new byte[2048];
            
            while ((count = in2.read(b)) > 0) {
                out.write(b, 0, count);
            }
            in2.close();
            out.closeEntry();
            out.close();
        } catch (FileNotFoundException ex) {
            amnesia.config.DebugOutput.exception(ex);
            amnesia.config.DebugOutput.println("mexssage zip"+ex.getMessage());
            amnesia.config.DebugOutput.exception(ex);
        } catch (IOException ex) {
            amnesia.config.DebugOutput.exception(ex);
            amnesia.config.DebugOutput.println("mexssage zip io"+ex.getMessage());
            amnesia.config.DebugOutput.exception(ex);
        }
        
        
        // out put file 
        
        amnesia.config.DebugOutput.println("done orgiginal data");
    }

    @Override
    public int getDataColumns() {
        return this.sizeOfCol;
    }

    @Override
    public SimpleDateFormat getDateFormat(int column) {
        return new SimpleDateFormat("dd/MM/yyyy");
    }

    @Override
    public boolean valuesMasked() {
        return this.valuesMasked;
    }

    @Override
    public void setMask(int column, int[] positions, char character,String option) {
        boolean changed = false;
        int stringCount;
        if(dictionary.isEmpty() && dictHier.isEmpty()){
            amnesia.config.DebugOutput.println("Both empy load data");
            stringCount = 1;
        }
        else if(!dictionary.isEmpty() && !dictHier.isEmpty()){
            amnesia.config.DebugOutput.println("Both have values");
            if(dictionary.getMaxUsedId() > dictHier.getMaxUsedId()){
                stringCount = dictionary.getMaxUsedId()+1;
            }
            else{
                stringCount = dictHier.getMaxUsedId()+1;
            }
        }
        else if(dictionary.isEmpty()){
            amnesia.config.DebugOutput.println("Dict data empty");
            stringCount = dictHier.getMaxUsedId()+1;
        }
        else{
            amnesia.config.DebugOutput.println("Dict hier empty");
            stringCount = dictionary.getMaxUsedId()+1;
        }
        
        
        for(int i=0; i<this.sizeOfRows; i++){
            String var = dictionary.getIdToString((int)dataSet[i][column]);
            if(var == null){
                var = this.dictHier.getIdToString((int)dataSet[i][column]);
            }
            
            if(var.equals("NaN")){
                continue;
            }
            String before = var;
            
            if(option.equals("suffix")){
                var = new StringBuilder(var).reverse().toString();
            }
            
            for(int pos : positions){
                if(pos<var.length()){
                    var = var.substring(0,pos)+character+var.substring(pos+1);
                }
            }
            
            if(option.equals("suffix")){
                var = new StringBuilder(var).reverse().toString();
            }


            changed |= !var.equals(before);
            if (!dictionary.containsString(var) && !this.dictHier.containsString(var)){
                if(var.equals("NaN")){
                   dictionary.putIdToString(2147483646, var);
                   dictionary.putStringToId(var,2147483646);
    //                                        dictionary.put(counter1, tempDict);
                   dataSet[i][column] = 2147483646.0;
               }
               else{
                   dictionary.putIdToString(stringCount, var);
                   dictionary.putStringToId(var,stringCount);
    //                                    dictionary.put(counter1, tempDict);
                   dataSet[i][column] = stringCount;
                   stringCount++;
               }
           }
           else{
               //if string is present in the dictionary, get its id
               if(dictionary.containsString(var)){
                   int stringId = dictionary.getStringToId(var);
                   dataSet[i][column] = stringId;
               }
               else{
                   int stringId = this.dictHier.getStringToId(var);
                   dataSet[i][column] = stringId;
               }
           }
        }
        this.pseudoanonymized = true;
        this.valuesMasked |= changed;
        
        if(this.biggerSample.get(column) == null){
            return; // a set, or a column without values, has no example
        }
        String var = this.biggerSample.get(column);
        if(option.equals("suffix")){
            var = new StringBuilder(var).reverse().toString();
        }

        for(int pos : positions){
            if(pos<var.length()){
                var = var.substring(0,pos)+character+var.substring(pos+1);
            }
        }

        if(option.equals("suffix")){
            var = new StringBuilder(var).reverse().toString();
        }
        
        this.biggerSample.put(column, var);
    }
    
    @Override
    public Map<String, Double> getInformationLoss() {
        return this.informationLoss;
    }

    @Override
    public void setRegex(int column, char character, String regex) {
        boolean changed = false;
        int stringCount;
        if(dictionary.isEmpty() && dictHier.isEmpty()){
            amnesia.config.DebugOutput.println("Both empy load data");
            stringCount = 1;
        }
        else if(!dictionary.isEmpty() && !dictHier.isEmpty()){
            amnesia.config.DebugOutput.println("Both have values");
            if(dictionary.getMaxUsedId() > dictHier.getMaxUsedId()){
                stringCount = dictionary.getMaxUsedId()+1;
            }
            else{
                stringCount = dictHier.getMaxUsedId()+1;
            }
        }
        else if(dictionary.isEmpty()){
            amnesia.config.DebugOutput.println("Dict data empty");
            stringCount = dictHier.getMaxUsedId()+1;
        }
        else{
            amnesia.config.DebugOutput.println("Dict hier empty");
            stringCount = dictionary.getMaxUsedId()+1;
        }
        
        
        for(int i=0; i<this.sizeOfRows; i++){
            String var = dictionary.getIdToString((int)dataSet[i][column]);
            if(var == null){
                var = this.dictHier.getIdToString((int)dataSet[i][column]);
            }
            
            if(var.equals("NaN")){
                continue;
            }
            String before = var;
            
           
            var = var.replaceAll(regex, character+"");
            
            


            changed |= !var.equals(before);
            if (!dictionary.containsString(var) && !this.dictHier.containsString(var)){
                if(var.equals("NaN")){
                   dictionary.putIdToString(2147483646, var);
                   dictionary.putStringToId(var,2147483646);
    //                                        dictionary.put(counter1, tempDict);
                   dataSet[i][column] = 2147483646.0;
               }
               else{
                   dictionary.putIdToString(stringCount, var);
                   dictionary.putStringToId(var,stringCount);
    //                                    dictionary.put(counter1, tempDict);
                   dataSet[i][column] = stringCount;
                   stringCount++;
               }
           }
           else{
               //if string is present in the dictionary, get its id
               if(dictionary.containsString(var)){
                   int stringId = dictionary.getStringToId(var);
                   dataSet[i][column] = stringId;
               }
               else{
                   int stringId = this.dictHier.getStringToId(var);
                   dataSet[i][column] = stringId;
               }
           }
        }
        this.pseudoanonymized = true;
        this.valuesMasked |= changed;
        
        amnesia.config.DebugOutput.println("Regex "+regex);
        if(this.biggerSample.get(column) == null){
            return; // a set, or a column without values, has no example
        }
        String var = this.biggerSample.get(column);
        var = var.replaceAll(regex, character+"");
        this.biggerSample.put(column, var);
        
    }

    

}
