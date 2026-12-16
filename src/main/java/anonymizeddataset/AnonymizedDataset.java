/*
 * To change this license header, choose License Headers in Project Properties.
 * To change this template file, choose Tools | Templates
 * and open the template in the editor.
 */
package anonymizeddataset;

import exceptions.NotFoundValueException;
import algorithms.flash.GridNode;
import anonymizationrules.ImportedRules;
import data.Data;
import data.DiskData;
import data.RelSetData;
import data.SETData;
import dictionary.DictionaryString;
import hierarchy.Hierarchy;
import hierarchy.distinct.HierarchyImplString;
import hierarchy.ranges.HierarchyImplRangesDate;
import hierarchy.ranges.RangeDate;
import hierarchy.ranges.RangeDouble;
import java.awt.Color;
import java.awt.Component;
import java.io.BufferedWriter;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.ExceptionHandler;


/**
 *
 * @author jimakos
 */
public class AnonymizedDataset {
    private Data dataset = null;
    private String solutionNode = null;
    private Map<Integer, Hierarchy> quasiIdentifiers = null;
    private int[] qids = null;
    private boolean anonymizedTableRendered = false;
    private Map<Double, Double> rules = null;
    private Map<Integer, Set<String>> suppressedValues;
    private int []hierarchyLevel;
    private int start;
    private int length;
    private int []transformation;
    private ArrayList<LinkedHashMap> dataAnon;
    private String selectedAttrName = null;
    private Map<String, Set<String>> toSuppressJson = null;
    private int recordsTotal;
    private int recordsFiltered;
    private ArrayList<LinkedHashMap> dataOriginal;

    public AnonymizedDataset( Data _dataset, int _start, int _length, String _selectedNode,Map<Integer, Hierarchy> _quasiIdentifiers, Map<Integer, Set<String>> _toSuppress, String _selectedAttrNames, Map<String, Set<String>> _toSuppressJson) {      
        this.dataset = _dataset;
        this.start = _start;
        this.length = _length;
        this.solutionNode = _selectedNode;
        this.quasiIdentifiers = _quasiIdentifiers;
        this.suppressedValues = _toSuppress;
        this.selectedAttrName = _selectedAttrNames;
        this.toSuppressJson = _toSuppressJson;
        recordsTotal = dataset.getDataLenght();
        recordsFiltered = dataset.getDataLenght();
       
        int i = 0;
        if (quasiIdentifiers != null){
            this.qids = new int[quasiIdentifiers.size()];
            for (Map.Entry<Integer, Hierarchy> entry : quasiIdentifiers.entrySet()) {
                qids[i] = entry.getKey();
                i++;
            }
        }

        if ( solutionNode != null){
            if (solutionNode.contains(",")){
                String[]temp = solutionNode.split(",");
                transformation = new int[temp.length];
                for ( i = 0 ; i < temp.length ; i ++){
                    transformation[i] = Integer.parseInt(temp[i]);
                }
            }
            else{
                transformation = new int[1];
                transformation[0] = Integer.parseInt(solutionNode);
            }
        }
    }

    public void setStart(int start) {
        this.start = start;
    }
    
    public void setLength(int l){
        this.length = l;
    }
    
    public void renderAnonymizedTableDemographic(Map<Integer, Map<Integer,Object>> rules) throws NotFoundValueException{
        double [][]dataSet = this.dataset.getDataSet();
        Map <Integer,String> colNamesType = dataset.getColNamesType();
        Map <Integer,String> colNamesPosition = dataset.getColNamesPosition();
        LinkedHashMap linkedHashTemp = null;
        int count = 0;
        Object[][]columnData = null;
        int max;
        
        if ( start + length <= dataset.getRecordsTotal() ){
            max = start + length;
        }
        else{
            max = dataset.getRecordsTotal();
            length = dataset.getRecordsTotal()-start;
        }
        columnData = new Object[length][colNamesType.size()];
        for(int i=0; i< length; i++){
            for( int j = 0 ; j < this.dataset.getDataColumns() ; j ++ ){
                columnData[i][j] = dataSet[start+i][j];
            }
        }
        
        for(int column=0; column<dataSet[0].length; column++){
            String columnName = colNamesPosition.get(column);
            boolean anonymizeColumn = false;
            Hierarchy hierarchy = null; 
            
            if((count < qids.length) && (qids[count] == column)){
                anonymizeColumn = true;
                hierarchy = quasiIdentifiers.get(column);
                
                count++;
            }
            if(colNamesType.get(column).contains("int")){
                for(int line=0; line<columnData.length; line++){
                    if(anonymizeColumn){
                        int originalValue = ((Double)columnData[line][column]).intValue();
                        
                        if(rules.containsKey(start+line) && rules.get(line).containsKey(column)){
                            columnData[line][column] = rules.get(start+line).get(column);
                        }
                        
                        
                        if(columnData[line][column] == null){
                            columnData[line][column] = "(null)";
                            throw new NotFoundValueException("The value \""+originalValue+"\" is not in the hierarchy.");
                        }
                        if ( !columnData[line].equals("(null)")){
                            if ( columnData[line][column] instanceof Double) {
                                Double num = (Double)columnData[line][column];
                                columnData[line][column] = num.intValue();
                            }
                            else{
                                columnData[line][column] = columnData[line][column].toString();
                            }
                        }
                    }
                    else{      
                        if ((double) columnData[line][column] == 2147483646.0 || columnData[line][column].equals(Double.NaN)) {
                            columnData[line][column] = "(null)";
                        }
                        else {
                            Double num = (Double)columnData[line][column];
                            columnData[line][column] = num.intValue();
                        }
                    }
                }
            }
            else if(colNamesType.get(column).contains("double")){
                for(int line=0; line<columnData.length; line++){
                    
                    if(anonymizeColumn){
                        double originalValue = ((Double)columnData[line][column]);
                        
                        if(rules.containsKey(start+line) && rules.get(start+line).containsKey(column)){
                            columnData[line][column] = rules.get(start+line).get(column);
                        }
                        
                        
                        if(columnData[line][column] == null){
                            throw new NotFoundValueException("The value \""+originalValue+"\" is not in the hierarchy.");
                        }
                        if ( !columnData[line].equals("(null)")){
                            if ( columnData[line][column] instanceof Double) {
                                Double num = (Double)columnData[line][column];
                                columnData[line][column] = num;
                            }
                            else{
                                columnData[line][column] = columnData[line][column].toString();
                            }
                        }
                    }
                    else{
                        if ((double) columnData[line][column] == 2147483646.0 || columnData[line][column].equals(Double.NaN)) {
                            columnData[line][column] = "(null)";
                        }
                        else {
                            // As it is: a decimal that is not anonymized was shown without its decimals (63.5 as 63).
                            columnData[line][column] = (Double)columnData[line][column];
                        }

                    }
                }
            }
            else{
                for(int line=0; line<columnData.length; line++){

                    //Double d = (Double)columnData[line][column];
                    //columnData[line][column] = dictionary.getIdToString(d.intValue());

                    if(anonymizeColumn){
                        if(colNamesType.get(column).contains("date")){
//                            amnesia.config.DebugOutput.println("Data date "+columnData[line][column]);
                            Double num = (Double)columnData[line][column];
                            String originalValue = dataset.getDictionary().getIdToString().get(num.intValue());
                            if(originalValue == null){
                                originalValue = HierarchyImplString.getWholeDictionary().getIdToString().get(num.intValue());
                            }

                            if(rules.containsKey(start+line) && rules.get(start+line).containsKey(column)){
                                columnData[line][column] = rules.get(start+line).get(column);
                            }
                            
                            if(columnData[line][column] == null){
                                throw new NotFoundValueException("The value \""+originalValue+"\" is not in the hierarchy.");
                            }
                        }
                        else{
                            if(rules.containsKey(start+line) && rules.get(start+line).containsKey(column)){
                                columnData[line][column] = rules.get(start+line).get(column);
                            }
//                            Object value = anonymizeValue(columnData[line][column], hierarchy, level);
                            if(columnData[line][column] == null){
                                Double num = (Double)columnData[line][column];
                                String originalValue = dataset.getDictionary().getIdToString().get(num.intValue());
                                throw new NotFoundValueException("The value \""+originalValue+"\" is not in the hierarchy.");
                            }
                            if(columnData[line][column] instanceof String && ((String)columnData[line][column]).equals("(null)")){
                                columnData[line][column] = "(null)";
                            }
                            else{
                                
                                columnData[line][column] = hierarchy.getDictionary().getIdToString().get(((Double)columnData[line][column]).intValue());
                                if(columnData[line][column]==null){
                                    columnData[line][column] = dataset.getDictionary().getIdToString().get(((Double)columnData[line][column]).intValue());
                                }
                                
                                if(columnData[line][column].equals("NaN")){
                                    columnData[line][column] = "(null)";
                                }
                            }
                            
                        }
                    }
                    else{
                       Double num = (Double)columnData[line][column];
                        columnData[line][column] = dataset.getDictionary().getIdToString().get(num.intValue());
                        if(columnData[line][column] == null){
                            
                            columnData[line][column] = HierarchyImplString.getWholeDictionary().getIdToString().get(num.intValue());
                        }
                        if ( ((String)columnData[line][column]).equals("NaN")){
                            columnData[line][column] = "(null)";
                        } 
                    }
                }
            }  
        }
        
        
        dataAnon = new ArrayList<LinkedHashMap>();
        
        for ( int i = 0 ; i < columnData.length ; i ++){
            linkedHashTemp = new LinkedHashMap<>();
            for (int j = 0 ; j < colNamesType.size() ; j ++){
                if (colNamesType.get(j).equals("double")){
                    linkedHashTemp.put(dataset.getColumnByPosition(j), columnData[i][j]);
                }
                else if (colNamesType.get(j).equals("int")){
                    linkedHashTemp.put(dataset.getColumnByPosition(j), columnData[i][j]);
                }
                else{
//                    DictionaryString dict = dataset.getDictionary().get(j);
                    linkedHashTemp.put(dataset.getColumnByPosition(j), columnData[i][j]);
                    
                }
            }
            
            dataAnon.add(linkedHashTemp);
        }
    }
    
    
    /**
     * renders anonymized dataset
     */
    public void renderAnonymizedTable() throws ParseException, NotFoundValueException{
        double [][]dataSet = this.dataset.getDataSet();
        Map <Integer,String> colNamesType = null;
        Map <Integer,String> colNamesPosition = null;
//        Map <Integer,DictionaryString> dictionaries = null;
        DictionaryString dictionary = null;
        Object columnName = null;
        Object[][]columnData = null;
        LinkedHashMap linkedHashTemp = null;
        Map<Integer,Integer> immediateTranslationLevel = new HashMap<Integer,Integer>();
        int max;
            
        if ( start + length <= dataset.getRecordsTotal() ){
            max = start + length;
        }
        else{
            max = dataset.getRecordsTotal();
            length = dataset.getRecordsTotal()-start;
        }
        
        colNamesType = dataset.getColNamesType();
        colNamesPosition = dataset.getColNamesPosition();
        dictionary = dataset.getDictionary();
        
        //compute data of first column with line numbers
        columnName = "line#";
        columnData = new Object[length][colNamesType.size()];
        
        for(int i=0; i< length; i++){
            for( int j = 0 ; j < colNamesType.size() ; j ++ ){
                columnData[i][j] = dataSet[start+i][j];
            }
        }

        int count = 0;
        hierarchyLevel = new int[dataSet[0].length];
        for (int i = 0 ; i < hierarchyLevel.length ; i++){
            hierarchyLevel[i] = 0;
        }
        for(int i=0; i<qids.length; i++){
            immediateTranslationLevel.put(qids[i], i);
        }
        Arrays.sort(qids);
//        amnesia.config.DebugOutput.println("transormation "+Arrays.toString(transformation) +" qids "+Arrays.toString(qids));
        for(int column=0; column<dataSet[0].length; column++){
            
            columnName = colNamesPosition.get(column);
            boolean anonymizeColumn = false;
            Hierarchy hierarchy = null;
            int level = 0;
            
            if((count < qids.length) && (qids[count] == column)){
                anonymizeColumn = true;
                hierarchy = quasiIdentifiers.get(column);
//                amnesia.config.DebugOutput.println("column "+column+" hier "+quasiIdentifiers);
                level = transformation[immediateTranslationLevel.get(column)];
                count++;
                hierarchyLevel [column] = level;
            }

            if(colNamesType.get(column).contains("int")){
                
                for(int line=0; line<columnData.length; line++){
                    if(anonymizeColumn && level > 0){
                        int originalValue = ((Double)columnData[line][column]).intValue();
                        columnData[line][column] = anonymizeValue(columnData[line][column], hierarchy, level);
                        if(columnData[line][column] == null){
                            columnData[line][column] = "(null)";
                            throw new NotFoundValueException("The value \""+originalValue+"\" is not in the hierarchy.");
                        }
                        if ( !columnData[line].equals("(null)")){
                            if ( !hierarchy.getHierarchyType().equals("range")) {
                                Double num = (Double)columnData[line][column];
                                columnData[line][column] = num.intValue();
                            }
                            else{
                                columnData[line][column] = columnData[line][column].toString();
                            }
                        }
                    }
                    else{      
                        if ((double) columnData[line][column] == 2147483646.0 || columnData[line][column].equals(Double.NaN)) {
                            columnData[line][column] = "(null)";
                        }
                        else {
                            Double num = (Double)columnData[line][column];
                            columnData[line][column] = num.intValue();
                        }
                    }
                }
            }
            else if(colNamesType.get(column).contains("double")){
                for(int line=0; line<columnData.length; line++){
                    
                    if(anonymizeColumn && level > 0){
//                        amnesia.config.DebugOutput.println("level double "+level+" hierarchy "+hierarchy.getName()+"value "+columnData[line][column]);
                        double originalValue = ((Double)columnData[line][column]);
                        columnData[line][column] = anonymizeValue(columnData[line][column], hierarchy, level);
                        if(columnData[line][column] == null){
                            throw new NotFoundValueException("The value \""+originalValue+"\" is not in the hierarchy.");
                        }
                        if ( !columnData[line].equals("(null)")){
                            if ( !hierarchy.getHierarchyType().equals("range")) {
                                Double num = (Double)columnData[line][column];
                                columnData[line][column] = num;
                            }
                            else{
                                columnData[line][column] = columnData[line][column].toString();
                            }
                        }
//                        columnData[line][column] = anonymizeValue(columnData[line][column], hierarchy, level);
//                        if ( hierarchy.getHierarchyType().equals("range")) {
//                            columnData[line][column] = columnData[line][column].toString();
//                        }
                    }
                    else{
//                        if(hierarchy!=null){
//                            amnesia.config.DebugOutput.println("level double "+level+" hierarchy "+hierarchy.getName());
//                        }
                        if ((double) columnData[line][column] == 2147483646.0 || columnData[line][column].equals(Double.NaN)) {
                            columnData[line][column] = "(null)";
                        }
                        else {
                            // As it is: a decimal that is not anonymized was shown without its decimals (63.5 as 63).
                            columnData[line][column] = (Double)columnData[line][column];
                        }

//                        if ( columnData[line][column].equals(Double.NaN)){
//                            columnData[line][column] = "(null)";
//                        }
                    }
                }
            }
            else{
                
//                DictionaryString dictionary = dictionaries.get(column);
                for(int line=0; line<columnData.length; line++){
                    
                    //Double d = (Double)columnData[line][column];
                    //columnData[line][column] = dictionary.getIdToString(d.intValue());
                    
                    if(anonymizeColumn && level > 0){
                        if(colNamesType.get(column).contains("date")){
//                            amnesia.config.DebugOutput.println("Data date "+columnData[line][column]);
                            Double num = (Double)columnData[line][column];
                            String originalValue = dataset.getDictionary().getIdToString().get(num.intValue());
                            if(originalValue == null){
                                if(this.dataset instanceof DiskData){
                                    Date date = new Date(((Double)columnData[line][column]).longValue());
                                    SimpleDateFormat df2 = new SimpleDateFormat("dd/MM/yyyy");
                                    originalValue = df2.format(date);
                                }
                                else{
                                    originalValue = HierarchyImplString.getWholeDictionary().getIdToString().get(num.intValue());
                                }
                            }
                            columnData[line][column] = anonymizeValue(originalValue, hierarchy, level); 
                            if(columnData[line][column] == null){
                                throw new NotFoundValueException("The value \""+originalValue+"\" is not in the hierarchy.");
                            }
                        }
                        else{
                            
                            Object value = anonymizeValue(columnData[line][column], hierarchy, level);
                            if(value == null){
                                Double num = (Double)columnData[line][column];
                                String originalValue = dataset.getDictionary().getIdToString().get(num.intValue());
                                throw new NotFoundValueException("The value \""+originalValue+"\" is not in the hierarchy.");
                            }
                            if(value instanceof String && ((String)value).equals("(null)")){
                                columnData[line][column] = "(null)";
                            }
                            else{
                                
                                columnData[line][column] = hierarchy.getDictionary().getIdToString().get(((Double)value).intValue());
                                if(columnData[line][column]==null){
                                    columnData[line][column] = dataset.getDictionary().getIdToString().get(((Double)value).intValue());
                                }
                                
                                if(columnData[line][column].equals("NaN")){
                                    columnData[line][column] = "(null)";
                                }
                            }
                            
                        }
                        
                       
                        
                        //
                    }
                    else {
                        
                        if(this.dataset instanceof DiskData && colNamesType.get(column).contains("date")){
                            Date date = new Date(((Double)columnData[line][column]).longValue());
                            SimpleDateFormat df2 = new SimpleDateFormat("dd/MM/yyyy");
                            columnData[line][column] = df2.format(date);
                        }
                        else{
                            Double num = (Double)columnData[line][column];
                            columnData[line][column] = dataset.getDictionary().getIdToString().get(num.intValue());
                            if(columnData[line][column] == null){

                                columnData[line][column] = HierarchyImplString.getWholeDictionary().getIdToString().get(num.intValue());
                            }
                            if ( ((String)columnData[line][column]).equals("NaN")){
                                columnData[line][column] = "(null)";
                            } 
                        }
                        
                        
                    }
                }
            }
        }

        dataAnon = new ArrayList<LinkedHashMap>();
        
        for ( int i = 0 ; i < columnData.length ; i ++){
            linkedHashTemp = new LinkedHashMap<>();
            for (int j = 0 ; j < colNamesType.size() ; j ++){
                if (colNamesType.get(j).equals("double")){
                    linkedHashTemp.put(dataset.getColumnByPosition(j), columnData[i][j]);
                }
                else if (colNamesType.get(j).equals("int")){
                    linkedHashTemp.put(dataset.getColumnByPosition(j), columnData[i][j]);
                }
                else{
//                    DictionaryString dict = dataset.getDictionary().get(j);
                    linkedHashTemp.put(dataset.getColumnByPosition(j), columnData[i][j]);

                }
            }

            dataAnon.add(linkedHashTemp);
        }
    }
    
    private boolean isSuppressed(Object[] data){
        
        if (this.suppressedValues == null)
            return false;

        Object[] checkArr = new Object[1];
        
        //check for each and every qid if is suppressed
        for(int i=0; i<qids.length; i++){
            Set<String> suppressed = this.suppressedValues.get(qids[i]);
            if(suppressed != null){
                checkArr[0] = data[i];
                if(suppressed.contains(Arrays.toString(checkArr)))
                    return true;
            }
        }
        
        //check for all qids combined
        Set<String> suppressed = this.suppressedValues.get(-1);
        if(suppressed != null){
            if(suppressed.contains(Arrays.toString(data))){
                return true;
            }
        }

        return false;
    }
    
    /**
     * render anonymized table when dataset is set-valued
     * @param rules
     */
    public void renderAnonymizedTable(Map<Double, Double> rules, DictionaryString dictionary) throws NotFoundValueException {
        this.rules = rules;
        double [][]dataSet = this.dataset.getDataSet();
        Map <Integer,String> colNamesType = null;
        Map <Integer,String> colNamesPosition = null;
//        Map <Integer,DictionaryString> dictionaries = null;
        //DictionaryString dictionary = null;
        Object columnName = null;
        Object[][]columnData = null;
        LinkedHashMap linkedHashTemp = null;
        int max;
        
        colNamesType = dataset.getColNamesType();
        colNamesPosition = dataset.getColNamesPosition();
        //dictionary = dataset.getDictionary();

        if ( start + length <= dataset.getRecordsTotal() ){
            max = start + length;
        }
        else{
            max = dataset.getRecordsTotal();
            length = dataset.getRecordsTotal()-start;
        }

        //compute data of first column with line numbers
        columnName = "line#";
        columnData = new Object[length][colNamesType.size()];       
//        DictionaryString dictionary = dictionaries.get(0);
        dataAnon = new ArrayList<LinkedHashMap>();
        
        
        int line = 0;
        for (int i = start ; i < max ; i++){
            Object []row = new Object[1];
            Set<String> rowset = new HashSet<>();
            for (int j = 0 ;  j < dataSet[i].length ; j ++ ){
                Double value = null;
                if(rules != null && !rules.isEmpty()){
                    value = rules.get(dataSet[i][j]);
                    
                    if(value == null){
                        value = dataSet[i][j];
                        throw new NotFoundValueException("Value \""+dataset.getDictionary().getIdToString(value.intValue())+"\" is not set in the hierarchy tree");

                    }
                }
                else{
                    value = dataSet[i][j];
                }
                rowset.add(dictionary.getIdToString(value.intValue()) == null ? dataset.getDictionary().getIdToString(value.intValue()) : dictionary.getIdToString(value.intValue()));
            }
            
            StringBuilder sb = new StringBuilder();
            int count=0;
            for(String str : rowset){
                sb.append(str);
                if(count != rowset.size()-1)
                    sb.append(((SETData)dataset).getDelimiter());
                count++;
            }
            
            row[0] = sb.toString();
            linkedHashTemp = new LinkedHashMap<>();
            String newRow = null;
            for ( int k = 0 ; k < row.length ; k ++){
                if ( k == 0){
                    newRow = row[k].toString();
                }
                else{
                    newRow = newRow + ((SETData)dataset).getDelimiter() + row[k].toString();
                }
            }
            linkedHashTemp.put(colNamesPosition.get(0), newRow);
            dataAnon.add(linkedHashTemp);
            row = null;
        }
    }
    
    
    public void renderAnonymizedDiskTable(){
        LinkedHashMap linkedHashTemp = null;
        int max;
        int count = 0;
        DiskData diskData = (DiskData) dataset;
        Map <Integer,String> colNamesType = null;
        Map <Integer,String> colNamesPosition = null;
        colNamesType = dataset.getColNamesType();
        colNamesPosition = dataset.getColNamesPosition();
        Object[][]columnData = null;
        double[][] originalData = null;
        double[][] anonymizedData = null;
        double[][][] originalAnon = null;

        if ( start + length <= dataset.getRecordsTotal() ){
            max = start + length;
        }
        else{
            max = dataset.getRecordsTotal();
            length = dataset.getRecordsTotal()-start;
        }
        
        amnesia.config.DebugOutput.println("max "+max+" start "+start+" length "+length);
        
        originalAnon = diskData.getOriginalAnonSet(start, max);
        originalData = originalAnon[0];
        anonymizedData = originalAnon[1];
        boolean[] suppressedRow = new boolean[anonymizedData.length];
        for(int i = 0; i < anonymizedData.length; i++){
            suppressedRow[i] = Double.isNaN(anonymizedData[i][0]);
            if(suppressedRow[i]){
                anonymizedData[i] = originalData[i].clone(); // replaced below, never shown
            }
        }
        columnData = new Object[length][colNamesType.size()];
        for(int i = 0; i < length; i ++){
            for( int j = 0 ; j < colNamesType.size() ; j ++ ){
                columnData[i][j] = originalData[i][j];
            }
        }
        
        
        
        for(int column=0; column<colNamesType.size(); column++){
            
            String columnName = colNamesPosition.get(column);
            boolean anonymizeColumn = false;
            Hierarchy hierarchy = null;
            
            if((count < qids.length) && (qids[count] == column)){
                anonymizeColumn = true;
                hierarchy = quasiIdentifiers.get(column);
//                level = transformation[count];
        
                count++;
            }
            
            if(colNamesType.get(column).equals("int")){
                for(int line=0; line<columnData.length; line++){
                    if(anonymizeColumn && hierarchy!=null){
                        if(hierarchy.getHierarchyType().equals("range") || hierarchy.getHierarchyType().contains("demographic")){
                            amnesia.config.DebugOutput.println("Mpainei sto anonymize");
                            if (anonymizedData[line][column] == originalData[line][column] && (hierarchy.getDictionary() == null || !hierarchy.getDictionary().containsId((int)originalData[line][column]))){
                                columnData[line][column] = (int) originalData[line][column];
                                if(anonymizedData[line][column] == 2147483646.0){
                                   columnData[line][column] = "(null)" ;
                                }
                            }
                            else{
                                columnData[line][column] = hierarchy.getDictionary().getIdToString((int) anonymizedData[line][column]);
                                if(anonymizedData[line][column] == 2147483646.0){
                                   columnData[line][column] = "(null)" ;
                                }
                                
                                if(!columnData[line][column].equals("(null)") && !((String)columnData[line][column]).contains("-")){
                                    try{
                                       columnData[line][column] = ((Double)Double.parseDouble((String)columnData[line][column])).intValue();
                                    }catch(NumberFormatException e){
                                        amnesia.config.DebugOutput.exception(e);
                                        columnData[line][column] = hierarchy.getDictionary().getIdToString((int) anonymizedData[line][column]);
                                    }
                                }
                            }
                        }
                        else{
                            if(anonymizedData[line][column] == 2147483646.0){
                                columnData[line][column] = "(null)" ;
                            }
                            else{
                                columnData[line][column] = (int)  anonymizedData[line][column];
                            }
                        }
                    }
                    else{
                        if(originalData[line][column] == 2147483646.0){
                            columnData[line][column] = "(null)" ;
                        }
                        else{
                            columnData[line][column] = (int)  originalData[line][column];
                        }
                    }
                }
            }
            else if(colNamesType.get(column).equals("double")){
                for(int line=0; line<columnData.length; line++){
                    if(anonymizeColumn && hierarchy!=null){
                        if(hierarchy.getHierarchyType().equals("range") || hierarchy.getHierarchyType().contains("demographic")){
                            if (anonymizedData[line][column] == originalData[line][column] && (hierarchy.getDictionary() == null || !hierarchy.getDictionary().containsId((int)originalData[line][column]))){
                                columnData[line][column] =  originalData[line][column];
                                if(anonymizedData[line][column] == 2147483646.0){
                                   columnData[line][column] = "(null)" ;
                                }
                            }
                            else{
                                columnData[line][column] = hierarchy.getDictionary().getIdToString((int) anonymizedData[line][column]);
                                if(anonymizedData[line][column] == 2147483646.0){
                                   columnData[line][column] = "(null)" ;
                                }
                            }
                        }
                        else{
                            if(anonymizedData[line][column] == 2147483646.0){
                                columnData[line][column] = "(null)" ;
                            }
                            else{
                                columnData[line][column] = anonymizedData[line][column];
                            }
                        }
                    }
                    else{
                        if(originalData[line][column] == 2147483646.0){
                            columnData[line][column] = "(null)" ;
                        }
                        else{
                            columnData[line][column] = originalData[line][column];
                        }
                    }
                }
            }
            else{
                for(int line=0; line<columnData.length; line++){
                    if(anonymizeColumn && hierarchy!=null){
                        if(hierarchy.getNodesType().equals("date")){
                            
                            DictionaryString dictResult = ((HierarchyImplRangesDate) hierarchy).getDictResults();
                            DictionaryString dictOriginal = hierarchy.getDictionaryData();
                            if(originalData[line][column] == anonymizedData[line][column]){
                                if(anonymizedData[line][column] == 2147483646.0){
                                   columnData[line][column] = "(null)" ;
                                }
                                else{
                                    Date date = new Date((long)anonymizedData[line][column]);
                                    SimpleDateFormat df2 = new SimpleDateFormat("dd/MM/yyyy");
                                    columnData[line][column] = df2.format(date);
                                }
                            }
                            else{
                                columnData[line][column] = ((HierarchyImplRangesDate) hierarchy).getDictResults().getIdToString((int) anonymizedData[line][column]);
                                if(anonymizedData[line][column] == 2147483646.0){
                                   columnData[line][column] = "(null)" ;
                                }
                            }
                            
                        }
                        else{
                            
                            if (anonymizedData[line][column] == originalData[line][column]){
                                columnData[line][column] =  dataset.getDictionary().getIdToString((int) anonymizedData[line][column]);
                                if(columnData[line][column] == null){
                                    columnData[line][column] = HierarchyImplString.getWholeDictionary().getIdToString((int) anonymizedData[line][column]);
                                }
                            }
                            else{
                                
                                columnData[line][column] = HierarchyImplString.getWholeDictionary().getIdToString((int) anonymizedData[line][column]);
                            }
                            
                            if(anonymizedData[line][column] == 2147483646.0){
                                columnData[line][column] = "(null)" ;
                            }
                        }
                    }
                    else{
                        if(dataset.getColNamesType().get(column).equals("date")){
                            columnData[line][column] = dataset.getDictionary().getIdToString((int) originalData[line][column]);
                            if(columnData[line][column]==null){
                                
                                Date date = new Date((long)originalData[line][column]);
                                SimpleDateFormat df2 = new SimpleDateFormat("dd/MM/yyyy");
                                columnData[line][column] = df2.format(date);
                            }

                            if(originalData[line][column] == 2147483646.0){
                                columnData[line][column] = "(null)" ;
                            }
                        }
                        else{
                           columnData[line][column] = dataset.getDictionary().getIdToString((int) originalData[line][column]);
                            if(columnData[line][column] == null){
                               columnData[line][column] = HierarchyImplString.getWholeDictionary().getIdToString((int) originalData[line][column]);
                            }
                            
                            if(columnData[line][column].equals("NaN")){
                                columnData[line][column] = "(null)" ;
                            }
                        }
                    }
                } 
            }
        }
        
        for(int i = 0; i < suppressedRow.length; i++){
            if(suppressedRow[i]){
                Arrays.fill(columnData[i], "(suppressed)");
            }
        }
        dataAnon = new ArrayList<LinkedHashMap>();
        for(int i=0; i<columnData.length; i++){
            linkedHashTemp = new LinkedHashMap<>();
            for(int j=0; j<colNamesType.size() ; j ++){
                linkedHashTemp.put(dataset.getColumnByPosition(j), columnData[i][j]);
            }
            dataAnon.add(linkedHashTemp);
        }
        
        
       
    }
    
    
    public void renderAnonymizedTable(Map<Integer, Map<Object,Object>> rules) throws ParseException, Exception{
        LinkedHashMap linkedHashTemp = null;
        int max;
        RelSetData dataRelSet = (RelSetData) dataset;
        double[][] setData = dataRelSet.getSet();
        double[][] relData = dataRelSet.getDataSet();
        Map <Integer,String> colNamesType = null;
        Map <Integer,String> colNamesPosition = null;
        Map<Object,Object> rulesSet =  rules.get(dataRelSet.getSetColumn());
        Map<Object,Object> rulesRelational = null;
        Object columnName = null;
        Object[][]columnData = null;
        
        
        colNamesType = dataset.getColNamesType();
        colNamesPosition = dataset.getColNamesPosition();
        
        if ( start + length <= dataset.getRecordsTotal() ){
            max = start + length;
        }
        else{
            max = dataset.getRecordsTotal();
            length = dataset.getRecordsTotal()-start;
        }
        
        columnName = "line#";
        columnData = new Object[length][colNamesType.size()];
        
        for(int i=0; i< length; i++){
            for( int j = 0 ; j < colNamesType.size() ; j ++ ){
                columnData[i][j] = relData[start+i][j];
            }
        }

        int count = 0;
        hierarchyLevel = new int[relData[0].length];
        for (int i = 0 ; i < hierarchyLevel.length ; i++){
            hierarchyLevel[i] = 0;
        }
        dataAnon = new ArrayList<LinkedHashMap>();
        
        for(int column=0; column<relData[0].length; column++){
            
            columnName = colNamesPosition.get(column);
            boolean anonymizeColumn = false;
            Hierarchy hierarchy = null;
            int level = 0;
            
            if((count < qids.length) && (qids[count] == column)){
                anonymizeColumn = true;
                hierarchy = quasiIdentifiers.get(column);
//                level = transformation[count];
                count++;
                hierarchyLevel [column] = level;
            }
            
            
            hierarchy = quasiIdentifiers.get(column);
            // set
            if(colNamesType.get(column).equals("set")){
                DictionaryString dictHierSet = hierarchy.getDictionary();
                for (int i = start ; i < max ; i++){
                    
                    Object []row = new Object[1];
                    Set<String> rowset = new HashSet<>();
                    for (int j = 0 ;  j < setData[i].length ; j ++ ){
                        Double value = null;
                        if(rulesSet != null && !rulesSet.isEmpty()){
                            if(rulesSet.get(setData[i][j]) == null){
                                throw new NotFoundValueException("Value \""+dataset.getDictionary().getIdToString(((Double)setData[i][j]).intValue())+"\" is not set in the hierarchy tree");
                            }
                            
                            value = (Double) rulesSet.get(setData[i][j]);
                            if(value == null){
                                value = setData[i][j];
                            }
                        }
                        else{
                            value = setData[i][j];
                        }
                        rowset.add(dictHierSet.getIdToString(value.intValue()) == null ? dataset.getDictionary().getIdToString(value.intValue()) : dictHierSet.getIdToString(value.intValue()));
                    }
                    
                    StringBuilder sb = new StringBuilder();
                    int countSet=0;
                    for(String str : rowset){
                        sb.append(str);
                        if(countSet != rowset.size()-1)
                            sb.append(dataRelSet.getSetDelimeter());
                        countSet++;
                    }

                    row[0] = sb.toString();
                    linkedHashTemp = new LinkedHashMap<>();
                    String newRow = null;
                    for ( int k = 0 ; k < row.length ; k ++){
                        if ( k == 0){
                            newRow = row[k].toString();
                        }
                        else{
                            newRow = newRow + dataRelSet.getSetDelimeter() + row[k].toString();
                        }
                    }
                    linkedHashTemp.put(dataset.getColumnByPosition(column), newRow);
                    dataAnon.add(linkedHashTemp);
                    row = null;
                }    
            }
            else if(colNamesType.get(column).equals("int")){
               /// Not Supported yet
                rulesRelational = rules.get(column);
//                amnesia.config.DebugOutput.println("Rules "+rulesRelational);
                for(int line=0; line<columnData.length; line++){
                    if(anonymizeColumn){
                        if(rulesRelational.get(columnData[line][column]) == null){
                            throw new NotFoundValueException("Value \""+((Double)columnData[line][column]).intValue()+"\" is not set in the hierarchy tree");
                        }
                        
                        if(hierarchy.getHierarchyType().equals("range")){
                            if(rulesRelational.get(columnData[line][column]) instanceof RangeDouble){
                                columnData[line][column] = ((RangeDouble)rulesRelational.get(columnData[line][column])).toString();
                            }
                            else{
//                                amnesia.config.DebugOutput.println("nan "+(Double)rulesRelational.get(columnData[line][column])+" boolean "+!Double.isNaN((Double)rulesRelational.get(columnData[line][column])));
                                if(((Double)rulesRelational.get(columnData[line][column])) == 2147483646.0 || ((Double)rulesRelational.get(columnData[line][column])).isNaN()){
                                    Object value = rulesRelational.get(new RangeDouble(Double.NaN,Double.NaN));
                                    if(value instanceof RangeDouble){
                                        columnData[line][column] = ((RangeDouble)rulesRelational.get(new RangeDouble(Double.NaN,Double.NaN))).toString();
                                    }
                                    else{
                                        columnData[line][column] = "(null)";
                                    }
                                }
                                else{
                                   columnData[line][column] = ((Double)rulesRelational.get(columnData[line][column])).intValue();
                                }
                                
                            }
                        }
                        else{
//                            amnesia.config.DebugOutput.println("Value "+columnData[line][column]);
//                            columnData[line][column] = ((Integer)rulesRelational.get(columnData[line][column])).intValue();
//                            columnData[line][column] = ((Double)rulesRelational.get(columnData[line][column])).intValue();
                            try{
                                columnData[line][column] = ((Double)rulesRelational.get(columnData[line][column])).intValue();
                            }catch(ClassCastException e){
                                columnData[line][column] = ((Integer)rulesRelational.get(columnData[line][column]));
                            }
                        }
                    }
                    else{
                        if ((double) columnData[line][column] == 2147483646.0) {
                            columnData[line][column] = "(null)";
                        }
                        else {
                            Double num = (Double)columnData[line][column];
                            columnData[line][column] = num.intValue();
                        }
                    }
                }
            }
            else if(colNamesType.get(column).equals("double")){
                rulesRelational = rules.get(column);
//                amnesia.config.DebugOutput.println("Rules "+rulesRelational);
                for(int line=0; line<columnData.length; line++){
                    if(anonymizeColumn){
                        if(rulesRelational.get(columnData[line][column]) == null){
                            throw new NotFoundValueException("Value \""+((Double)columnData[line][column])+"\" is not set in the hierarchy tree");
                        }
                        if(hierarchy.getHierarchyType().equals("range")){
                            
                            if(rulesRelational.get(columnData[line][column]) instanceof RangeDouble){
                                columnData[line][column] = ((RangeDouble)rulesRelational.get(columnData[line][column])).toString();
                            }
                            else{
                                if(((Double)rulesRelational.get(columnData[line][column])) == 2147483646.0 || ((Double)rulesRelational.get(columnData[line][column])).isNaN()){
                                    Object value = rulesRelational.get(new RangeDouble(Double.NaN,Double.NaN));
                                    if(value instanceof RangeDouble){
                                        columnData[line][column] = ((RangeDouble)rulesRelational.get(new RangeDouble(Double.NaN,Double.NaN))).toString();
                                    }
                                    else{
                                        columnData[line][column] = "(null)";
                                    }
                                }
                                else{
                                    columnData[line][column] = ((Double)rulesRelational.get(columnData[line][column]));
                                }
                            }
                            
                        }
                        else{
                            Double value = (Double)rulesRelational.get(columnData[line][column]);
                            columnData[line][column] = value.isNaN() ? "(null)" : value.toString();
                        }
                    }
                    else{
                        if (((Double) columnData[line][column]).equals(Double.NaN) || (double)columnData[line][column] == 2147483646.0) {
                            columnData[line][column] = "(null)";
                        }
                        else {
                            Double num = (Double)columnData[line][column];
                            columnData[line][column] = num.toString();
                        }
                    }
                }
            }
            else{
                /// Not Supported yet
                rulesRelational = rules.get(column);
//                amnesia.config.DebugOutput.println("Date rules "+rulesRelational);
                for(int line=0; line<columnData.length; line++){
                    if(anonymizeColumn){
                        if(rulesRelational.get(columnData[line][column]) == null){
                            throw new NotFoundValueException("Value \""+dataset.getDictionary().getIdToString(((Double)columnData[line][column]).intValue())+"\" is not set in the hierarchy tree");
                        }
                        
                        if(hierarchy.getHierarchyType().equals("range")){
                            if(rulesRelational.get(columnData[line][column]) instanceof RangeDate){
                                RangeDate rd = ((RangeDate)rulesRelational.get(columnData[line][column]));
                                columnData[line][column] = rd.dateToString(hierarchy.translateDateViaLevel(hierarchy.getHeight() - hierarchy.getLevel(rd)));
//                                columnData[line][column] = ((RangeDate)rulesRelational.get(columnData[line][column]))hn;
                            }
                            else{   
                                Double value = (Double)rulesRelational.get(columnData[line][column]);
                                if(value == 2147483646.0){
                                    Object tempVal = rulesRelational.get(new RangeDate(null,null));
                                    if(tempVal instanceof RangeDate){
                                        RangeDate rd = ((RangeDate)rulesRelational.get(new RangeDate(null,null)));
                                        columnData[line][column] = rd.dateToString(hierarchy.translateDateViaLevel(hierarchy.getHeight() - hierarchy.getLevel(rd)));
                                    }
                                    else{
                                        columnData[line][column] = "(null)";
                                    }
                                }
                                else{
//                                amnesia.config.DebugOutput.println("column Val"+rulesRelational.get(columnData[line][column]));
                                    columnData[line][column] = dataset.getDictionary().getIdToString().get(((Double)rulesRelational.get(columnData[line][column])).intValue()); 
                                    if(columnData[line][column] == null){
                                        columnData[line][column] = hierarchy.getDictionary().getIdToString().get(((Double)rulesRelational.get(columnData[line][column])).intValue());
                                    }
                                    
                                    if(columnData[line][column].equals("NaN")){
                                        columnData[line][column] = "(null)";
                                    }
                                }
                            }
                        }
                        else{
//                            amnesia.config.DebugOutput.println("dictionary hier \n"+hierarchy.getDictionary().getIdToString()+" dictionary hier data \n"+hierarchy.getDictionaryData().getIdToString()+" dictionary dataset \n"+dataset.getDictionary().getIdToString()+" value "+columnData[line][column]);
                            if(hierarchy.getDictionary().getIdToString().containsKey(((Double)rulesRelational.get(columnData[line][column])).intValue())){
                                columnData[line][column] = hierarchy.getDictionary().getIdToString().get(((Double)rulesRelational.get(columnData[line][column])).intValue());
                            }
                            else{
                               columnData[line][column] = dataset.getDictionary().getIdToString().get(((Double)rulesRelational.get(columnData[line][column])).intValue()); 
                            }
                            
                            if(columnData[line][column].equals("NaN")){
                                columnData[line][column] = "(null)";
                            }
                        }
                    }
                    else{
                        Double num = (Double)columnData[line][column];
                        columnData[line][column] = dataset.getDictionary().getIdToString().get(num.intValue());
                        if(columnData[line][column] == null){
                            columnData[line][column] = HierarchyImplString.getWholeDictionary().getIdToString(num.intValue());
                        }
                        if ( ((String)columnData[line][column]).equals("NaN")){
                            columnData[line][column] = "(null)";
                        }
                    }
                } 
            }
        }
        for ( int i = 0 ; i < columnData.length ; i ++){
            linkedHashTemp = new LinkedHashMap<>(dataAnon.get(i));
            for (int j = 0 ; j < colNamesType.size() ; j ++){
                if(!colNamesType.get(j).equals("set")){
                    if (colNamesType.get(j).equals("double")){
                        linkedHashTemp.put(dataset.getColumnByPosition(j), columnData[i][j]);
                    }
                    else if (colNamesType.get(j).equals("int")){
                        linkedHashTemp.put(dataset.getColumnByPosition(j), columnData[i][j]);
                    }
                    else{
    //                    DictionaryString dict = dataset.getDictionary().get(j);
                        linkedHashTemp.put(dataset.getColumnByPosition(j), columnData[i][j]);

                    }
                }
            }
            dataAnon.set(i, linkedHashTemp);
//            dataAnon.add(linkedHashTemp);
        }
        
//        for(int i=0; i<dataAnon.size(); i++){
//            amnesia.config.DebugOutput.println("i= "+i+" hashTample : "+dataAnon.get(i));
//        }
        //relational
    }
    
    public Object[][] exportDiskDataset(String file, Map<Integer, Hierarchy> quasiIdentifiers){
        DiskData data = (DiskData) this.dataset; 
        boolean printColumns = true;
        Map <Integer,String> colNamesType = null;
        Map <Integer,String> colNamesPosition = null;
        colNamesType = dataset.getColNamesType();
        colNamesPosition = dataset.getColNamesPosition();
        int start=0;
        int step = Math.max(1, dataset.getRecordsTotal()/4);
        int end = step;
        Map<String,Double> informationLoss = new HashMap(){{put("NCP",0.0);}};
        
        if(file != null){
            try {
                PrintWriter writer = new PrintWriter( new BufferedWriter(new OutputStreamWriter(new FileOutputStream(file, false), StandardCharsets.UTF_8)));
                writer.close();
            } catch (FileNotFoundException ex) {
                amnesia.config.DebugOutput.exception(ex);
            }
        }
        else{
            data.setInformationLoss(0.0);
        }
        
        while(end<=dataset.getRecordsTotal()){
            double[][][] originalAnon;
//            originalAnon = data.getOriginalAnonSet(start, end);
            Object[][]columnData = null;
            double[][] anonymizedData; 
//            anonymizedData = originalAnon[1];
            double[][] originalData;
//            originalData = originalAnon[0];
            
            
            originalAnon = data.getOriginalAnonSet(start, end);
            originalData = originalAnon[0];
            anonymizedData = originalAnon[1];
            // Suppressed records are not exported.
            final double[][] anonymizedRows = anonymizedData;
            int[] kept = java.util.stream.IntStream.range(0, anonymizedRows.length)
                    .filter(row -> !Double.isNaN(anonymizedRows[row][0])).toArray();
            if(kept.length < anonymizedRows.length){
                final double[][] originalRows = originalData;
                originalData = Arrays.stream(kept).mapToObj(row -> originalRows[row]).toArray(double[][]::new);
                anonymizedData = Arrays.stream(kept).mapToObj(row -> anonymizedRows[row]).toArray(double[][]::new);
            }
            if(kept.length == 0){
                anonymizedData = new double[0][colNamesType.size()];
            }

            columnData = new Object[anonymizedData.length][colNamesType.size()];
            int count = 0;



            for(int i=0; i< anonymizedData.length; i++){
                for( int j = 0 ; j < colNamesType.size() ; j ++ ){
                    columnData[i][j] = originalData[i][j];
                }
            }

            for(int column=0; column<colNamesType.size(); column++){
            
                String columnName = colNamesPosition.get(column);
                boolean anonymizeColumn = false;
                Hierarchy hierarchy = null;

                if((count < qids.length) && (qids[count] == column)){
                    anonymizeColumn = true;
                    hierarchy = quasiIdentifiers.get(column);
    //                level = transformation[count];
                    count++;
                }

                if(colNamesType.get(column).equals("int")){
                    for(int line=0; line<columnData.length; line++){
                        if(anonymizeColumn && hierarchy!=null){
                            if(hierarchy.getHierarchyType().equals("range") || hierarchy.getHierarchyType().equals("range_demographic")){

                                if (anonymizedData[line][column] == originalData[line][column] && (hierarchy.getDictionary() == null || !hierarchy.getDictionary().containsId((int)originalData[line][column]))){
                                    columnData[line][column] = (int) originalData[line][column];
                                    if(anonymizedData[line][column] == 2147483646.0){
                                       columnData[line][column] = "(null)" ;
                                    }
                                }
                                else{
                                    columnData[line][column] = hierarchy.getDictionary().getIdToString((int) anonymizedData[line][column]);
                                    if(anonymizedData[line][column] == 2147483646.0){
                                       columnData[line][column] = "(null)" ;
                                    }

                                    if(!columnData[line][column].equals("(null)") && !((String)columnData[line][column]).contains("-")){
                                        try{
                                           columnData[line][column] = ((Double)Double.parseDouble((String)columnData[line][column])).intValue();
                                        }catch(NumberFormatException e){
    //                                        e.printStackTrace();
                                            columnData[line][column] = hierarchy.getDictionary().getIdToString((int) anonymizedData[line][column]);
                                        }
                                    }
                                }
                            }
                            else{
                                if(anonymizedData[line][column] == 2147483646.0){
                                    columnData[line][column] = "(null)" ;
                                }
                                else{
                                    columnData[line][column] = (int)  anonymizedData[line][column];
                                }
                            }
                        }
                        else{
                            if(originalData[line][column] == 2147483646.0){
                                columnData[line][column] = "(null)" ;
                            }
                            else{
                                columnData[line][column] = (int)  originalData[line][column];
                            }
                        }
                    }
                }
                else if(colNamesType.get(column).equals("double")){
                    for(int line=0; line<columnData.length; line++){
                        if(anonymizeColumn && hierarchy!=null){
                            if(hierarchy.getHierarchyType().equals("range") || hierarchy.getHierarchyType().equals("range_demographic")){
                                if (anonymizedData[line][column] == originalData[line][column] && (hierarchy.getDictionary() == null || !hierarchy.getDictionary().containsId((int)originalData[line][column]))){
                                    columnData[line][column] =  originalData[line][column];
                                    if(anonymizedData[line][column] == 2147483646.0){
                                       columnData[line][column] = "(null)" ;
                                    }
                                }
                                else{
                                    columnData[line][column] = hierarchy.getDictionary().getIdToString((int) anonymizedData[line][column]);
                                    if(anonymizedData[line][column] == 2147483646.0){
                                       columnData[line][column] = "(null)" ;
                                    }
                                }
                            }
                            else{
                                if(anonymizedData[line][column] == 2147483646.0){
                                    columnData[line][column] = "(null)" ;
                                }
                                else{
                                    columnData[line][column] = anonymizedData[line][column];
                                }
                            }
                        }
                        else{
                            if(originalData[line][column] == 2147483646.0){
                                columnData[line][column] = "(null)" ;
                            }
                            else{
                                columnData[line][column] = originalData[line][column];
                            }
                        }
                    }
                }
                else{
                    for(int line=0; line<columnData.length; line++){
                        if(anonymizeColumn && hierarchy!=null){
                            if(hierarchy.getNodesType().equals("date")){

                                DictionaryString dictResult = ((HierarchyImplRangesDate) hierarchy).getDictResults();
                                DictionaryString dictOriginal = hierarchy.getDictionaryData();
                                if(originalData[line][column] == anonymizedData[line][column]){
                                    if(anonymizedData[line][column] == 2147483646.0){
                                       columnData[line][column] = "(null)" ;
                                    }
                                    else{
                                        Date date = new Date((long)anonymizedData[line][column]);
                                        SimpleDateFormat df2 = new SimpleDateFormat("dd/MM/yyyy");
                                        columnData[line][column] = df2.format(date);
                                    }
                                }
                                else{
                                    columnData[line][column] = ((HierarchyImplRangesDate) hierarchy).getDictResults().getIdToString((int) anonymizedData[line][column]);
                                    if(anonymizedData[line][column] == 2147483646.0){
                                       columnData[line][column] = "(null)" ;
                                    }
                                }

                            }
                            else{
                                if (anonymizedData[line][column] == originalData[line][column]){
                                    columnData[line][column] =  dataset.getDictionary().getIdToString((int) anonymizedData[line][column]);
                                    if(columnData[line][column] == null){
                                        columnData[line][column] = HierarchyImplString.getWholeDictionary().getIdToString((int) anonymizedData[line][column]);
                                    }
                                }
                                else{
                                    columnData[line][column] = HierarchyImplString.getWholeDictionary().getIdToString((int) anonymizedData[line][column]);
                                }

                                if(anonymizedData[line][column] == 2147483646.0){
                                    columnData[line][column] = "(null)" ;
                                }
                            }
                        }
                        else{
                            if(dataset.getColNamesType().get(column).equals("date")){
                                columnData[line][column] = dataset.getDictionary().getIdToString((int) originalData[line][column]);
                                if(columnData[line][column]==null){

                                    Date date = new Date((long)originalData[line][column]);
                                    SimpleDateFormat df2 = new SimpleDateFormat("dd/MM/yyyy");
                                    columnData[line][column] = df2.format(date);
                                }

                                if(originalData[line][column] == 2147483646.0){
                                    columnData[line][column] = "(null)" ;
                                }
                            }
                            else{
                               columnData[line][column] = dataset.getDictionary().getIdToString((int) originalData[line][column]);
                                if(columnData[line][column] == null){
                                   columnData[line][column] = HierarchyImplString.getWholeDictionary().getIdToString((int) originalData[line][column]);
                                }

                                if(columnData[line][column].equals("NaN")){
                                    columnData[line][column] = "(null)" ;
                                }
                            }
                        }
                    } 
                }
            }
            
            if(columnData.length == 0){
                // every record of this part is suppressed
            }
            else if(file == null){
                /// TODO: compute information loss metrics
                data.computeInformationLossMetrics(columnData,qids, quasiIdentifiers, suppressedValues);
                
            }
            else{
                data.export(file, null, columnData, qids, quasiIdentifiers, suppressedValues,printColumns);
            }
            printColumns = printColumns && columnData.length == 0;
            if(end==data.getRecordsTotal()){
                break;
            }
            else{
                start = end;
                end += step;
                if(end > data.getRecordsTotal()){
                    end = data.getRecordsTotal();
                }
            }
            
        }
        
        
        return null;
    }
    
    
    public Object[][] exportRelSetDataset(String file,Map<Integer,Map<Object,Object>> rules,Map<Integer, Hierarchy> quasiIdentifiers){
        /// Not supported yet
        RelSetData  data  = (RelSetData) this.dataset;
        double[][] setData = data.getSet();
        double[][] relData = data.getDataSet();
        Map<Object,Object> rulesSet = rules.get(data.getSetColumn());
        Map <Integer,String> colNamesType = null;
        Map <Integer,String> colNamesPosition = null;
        DictionaryString dictionary = null;
        Object columnName = null;
        Object[][]columnData = null;
        Map<Object,Object> rulesRelational = null;
        int count = 0 ;
        
        colNamesType = dataset.getColNamesType();
        colNamesPosition = dataset.getColNamesPosition();
        dictionary = dataset.getDictionary();
        columnName = "line#";
        columnData = new Object[dataset.getRecordsTotal()][colNamesType.size()];
        
        for(int i=0; i< relData.length; i++){
            for( int j = 0 ; j < colNamesType.size() ; j ++ ){
                columnData[i][j] = relData[start+i][j];
            }
        }
        
        for(int column=0; column<relData[0].length; column++){
            columnName = colNamesPosition.get(column);
            boolean anonymizeColumn = false;
            Hierarchy hierarchy = null;
            int level = 0;
            
            if((count < qids.length) && (qids[count] == column)){
                anonymizeColumn = true;
                hierarchy = quasiIdentifiers.get(column);
                count++;
            }
            
            if(colNamesType.get(column).contains("set")){
                
                for (int i = 0 ; i < dataset.getRecordsTotal() ; i++){
                    Object []row = new Object[1];
                    //row[0] = line++;
                    Set<String> rowset = new HashSet<>();
                    for (int j = 0 ;  j < setData[i].length ; j ++ ){
                        Double value = null;
                        if(rulesSet != null && !rulesSet.isEmpty()){
                            value = (Double) rulesSet.get(setData[i][j]);
                            if(value == null){
                                value = setData[i][j];
                            }
                        }
                        else{
                            value = setData[i][j];
                        }
                        
                        String anonymizeValue = hierarchy.getDictionary().getIdToString(value.intValue()) == null ? data.getDictionary().getIdToString(value.intValue()) : hierarchy.getDictionary().getIdToString(value.intValue());
                        rowset.add(anonymizeValue);
                    }

                    StringBuilder sb = new StringBuilder();
                    int countSet=0;
                    for(String str : rowset){
                        sb.append(str);
                        if(countSet != rowset.size()-1)
                            sb.append(data.getSetDelimeter());
                        countSet++;
                    }

                    row[0] = sb.toString();
                    
                    String newRow = null;

                    for ( int k = 0 ; k < row.length ; k ++){
                        if ( k == 0){
                            newRow = row[k].toString();
                        }
                        else{
                            newRow = newRow + data.getSetDelimeter() + row[k].toString();
                        }
                    }
                    columnData[i][column] = newRow;
                    row = null;
                }
            }
            else if(colNamesType.get(column).contains("int")){
                /// Not supperted yet
                rulesRelational = rules.get(column);
                for(int line=0; line<columnData.length; line++){
                    if(anonymizeColumn){
                        if(hierarchy.getHierarchyType().equals("range")){
                            if(rulesRelational.get(columnData[line][column]) instanceof RangeDouble){
                                columnData[line][column] = ((RangeDouble)rulesRelational.get(columnData[line][column])).toString();
                            }
                            else{
                                if(((Double)rulesRelational.get(columnData[line][column])) == 2147483646.0 || ((Double)rulesRelational.get(columnData[line][column])).isNaN()){
                                    Object value = rulesRelational.get(new RangeDouble(Double.NaN,Double.NaN));
                                    if(value instanceof RangeDouble){
                                        columnData[line][column] = ((RangeDouble)rulesRelational.get(new RangeDouble(Double.NaN,Double.NaN))).toString();
                                    }
                                    else{
                                        columnData[line][column] = "(null)";
                                    }
                                }
                                else{
                                    columnData[line][column] = ((Double)rulesRelational.get(columnData[line][column])).intValue();
                                }
                                
                                
                                
//                                Double value = (Double)rulesRelational.get(columnData[line][column]);
//                                if(value == 2147483646.0){
//                                    columnData[line][column] = ((Double)rulesRelational.get(new RangeDouble(Double.NaN,Double.NaN))).intValue();
//                                }
//                                else{
//                                    columnData[line][column] = ((Double)rulesRelational.get(columnData[line][column])).intValue();
//                                }
                            }
                        }
                        else{
//                            amnesia.config.DebugOutput.println("Value "+columnData[line][column]);
                            try{
                                columnData[line][column] = ((Double)rulesRelational.get(columnData[line][column])).intValue();
                            }catch(ClassCastException e){
                                columnData[line][column] = ((Integer)rulesRelational.get(columnData[line][column]));
                            }
//                            columnData[line][column] = ((Double)rulesRelational.get(columnData[line][column])).intValue();
                        }
                    }
                    else{
                        if ((double) columnData[line][column] == 2147483646.0) {
                            columnData[line][column] = "(null)";
                        }
                        else {
                            Double num = (Double)columnData[line][column];
                            columnData[line][column] = num.intValue();
                        }
                    }
                }
            }
            else if(colNamesType.get(column).contains("double")){
                rulesRelational = rules.get(column);
                for(int line=0; line<columnData.length; line++){
                    if(anonymizeColumn){
                        if(hierarchy.getHierarchyType().equals("range")){
                            if(rulesRelational.get(columnData[line][column]) instanceof RangeDouble){
                                columnData[line][column] = ((RangeDouble)rulesRelational.get(columnData[line][column])).toString();
                            }
                            else{
                                if(((Double)rulesRelational.get(columnData[line][column])) == 2147483646.0 || ((Double)rulesRelational.get(columnData[line][column])).isNaN()){
                                    Object value = rulesRelational.get(new RangeDouble(Double.NaN,Double.NaN));
                                    if(value instanceof RangeDouble){
                                        columnData[line][column] = ((RangeDouble)rulesRelational.get(new RangeDouble(Double.NaN,Double.NaN))).toString();
                                    }
                                    else{
                                        columnData[line][column] = "(null)";
                                    }
                                }
                                else{
                                    columnData[line][column] = ((Double)rulesRelational.get(columnData[line][column]));
                                }

//                                Double value = (Double)rulesRelational.get(columnData[line][column]);
//                                if(value == 2147483646.0){
//                                    columnData[line][column] = ((Double)rulesRelational.get(new RangeDouble(Double.NaN,Double.NaN)));
//                                }
//                                columnData[line][column] = ((Double)rulesRelational.get(columnData[line][column]));
                            }
                        }
                        else{
                            Double value = (Double)rulesRelational.get(columnData[line][column]);
                            columnData[line][column] = value.isNaN() ? "(null)" : (Object)value;
                        }
                    }
                    else{
                        if (((Double) columnData[line][column]).equals(Double.NaN) || (double) columnData[line][column] == 2147483646.0) {
                            columnData[line][column] = "(null)";
                        }
                        else {
                            Double num = (Double)columnData[line][column];
                            columnData[line][column] = num;
                        }
                    }
                }
            }
            else{
               rulesRelational = rules.get(column);
//                amnesia.config.DebugOutput.println("Date rules "+rulesRelational);
                for(int line=0; line<columnData.length; line++){
                    if(anonymizeColumn){
                        if(hierarchy.getHierarchyType().equals("range")){
                            if(rulesRelational.get(columnData[line][column]) instanceof RangeDate){
                                RangeDate rd = ((RangeDate)rulesRelational.get(columnData[line][column]));
                                columnData[line][column] = rd.dateToString(hierarchy.translateDateViaLevel(hierarchy.getHeight() - hierarchy.getLevel(rd)));
//                                columnData[line][column] = ((RangeDate)rulesRelational.get(columnData[line][column]))hn;
                            }
                            else{
                                Double value = (Double)rulesRelational.get(columnData[line][column]);
                                if(value == 2147483646.0){
                                    RangeDate rd = ((RangeDate)rulesRelational.get(new RangeDate(null,null)));
                                    columnData[line][column] = rd.dateToString(hierarchy.translateDateViaLevel(hierarchy.getHeight() - hierarchy.getLevel(rd)));
                                }
                                else{
//                                    amnesia.config.DebugOutput.println("column Val"+rulesRelational.get(columnData[line][column]));
                                    columnData[line][column] = dataset.getDictionary().getIdToString().get(((Double)rulesRelational.get(columnData[line][column])).intValue()); 
                                }
                            }
                        }
                        else{
//                            amnesia.config.DebugOutput.println("dictionary hier \n"+hierarchy.getDictionary().getIdToString()+" dictionary hier data \n"+hierarchy.getDictionaryData().getIdToString()+" dictionary dataset \n"+dataset.getDictionary().getIdToString()+" value "+columnData[line][column]);
                            if(hierarchy.getDictionary().getIdToString().containsKey(((Double)rulesRelational.get(columnData[line][column])).intValue())){
                                columnData[line][column] = hierarchy.getDictionary().getIdToString().get(((Double)rulesRelational.get(columnData[line][column])).intValue());
                            }
                            else{
                               columnData[line][column] = dataset.getDictionary().getIdToString().get(((Double)rulesRelational.get(columnData[line][column])).intValue()); 
                            }
                        }
                    }
                    else{
                        Double num = (Double)columnData[line][column];
                        columnData[line][column] = dataset.getDictionary().getIdToString().get(num.intValue());
                        if(columnData[line][column] == null){
                            columnData[line][column] = HierarchyImplString.getWholeDictionary().getIdToString().get(num.intValue());
                        }
                        if ( ((String)columnData[line][column]).equals("NaN")){
                            columnData[line][column] = "(null)";
                        }
                    }
                } 
            }
        }
        
        if(file == null){
            this.dataset.computeInformationLossMetrics(columnData,qids, this.quasiIdentifiers, suppressedValues);
        }
        else{
            data.export(file, null, columnData, qids, quasiIdentifiers, suppressedValues);
        }
        
        
        return null;
    }
    
    public Object[][] exportDataset(String file,Map<Double, Double> rules, Map<Integer, Hierarchy> quasiIdentifiers){
        this.rules = rules;
        this.rules = rules;
        double [][]dataSet = this.dataset.getDataSet();
        Map <Integer,String> colNamesType = null;
        Map <Integer,String> colNamesPosition = null;
//        Map <Integer,DictionaryString> dictionaries = null;
        DictionaryString dictionary = null;
        Object columnName = null;
        Object[][]columnData = null;
        LinkedHashMap linkedHashTemp = null;
        int max;
        
        colNamesType = dataset.getColNamesType();
        colNamesPosition = dataset.getColNamesPosition();
        dictionary = dataset.getDictionary();

        //compute data of first column with line numbers
        columnName = "line#";
        columnData = new Object[dataset.getRecordsTotal()][colNamesType.size()];     
//        DictionaryString dictionary = dictionaries.get(0);

        int line = 0;
        for (int i = 0 ; i < dataset.getRecordsTotal() ; i++){
            Object []row = new Object[1];
            //row[0] = line++;
            Set<String> rowset = new HashSet<>();
            for (int j = 0 ;  j < dataSet[i].length ; j ++ ){
                Double value = null;
                if(rules != null && !rules.isEmpty()){
                    value = rules.get(dataSet[i][j]);
                    if(value == null){
                        value = dataSet[i][j];
                    }
                }
                else{
                    value = dataSet[i][j];
                }
                String anonymized = quasiIdentifiers.get(0).getDictionary().getIdToString(value.intValue()) == null ? dataset.getDictionary().getIdToString(value.intValue()) :  quasiIdentifiers.get(0).getDictionary().getIdToString(value.intValue());
                rowset.add(anonymized);
            }
            
            StringBuilder sb = new StringBuilder();
            int count=0;
            for(String str : rowset){
                sb.append(str);
                if(count != rowset.size()-1)
                    sb.append(((SETData)dataset).getDelimiter());
                count++;
            }

            row[0] = sb.toString();
            linkedHashTemp = new LinkedHashMap<>();
            String newRow = null;
            
            for ( int k = 0 ; k < row.length ; k ++){
                if ( k == 0){
                    newRow = row[k].toString();
                }
                else{
                    newRow = newRow + ((SETData)dataset).getDelimiter() + row[k].toString();
                }
            }
            linkedHashTemp.put(colNamesPosition.get(0), newRow);
            columnData[i][0] = newRow;
            row = null;
        }
        
        if(file == null){
            this.dataset.computeInformationLossMetrics(columnData,qids, this.quasiIdentifiers, suppressedValues); 
        }
        else{
            this.dataset.export(file, null, columnData, null, null, suppressedValues);
        }
        return null;
    }
    
//    public Map<String,Integer> computeInformationLoss(Map<Integer, Map<Integer,Object>> rules){
//        Map<String,Integer> informationLossMetrics = new HashMap();
//        double [][]dataSet = this.dataset.getDataSet();
//        Map <Integer,String> colNamesType = dataset.getColNamesType();
//        Map <Integer,String> colNamesPosition = dataset.getColNamesPosition();
//        int count = 0;
//        Object[][]columnData = null;
//        
//        
//        columnData = new Object[dataSet.length][dataSet[0].length];
//        for(int i=0; i< columnData.length; i++){
//            for( int j = 0 ; j < this.dataset.getDataColumns() ; j ++ ){
//                columnData[i][j] = dataSet[start+i][j];
//            }
//        }
//        
//        for(int column=0; column<dataSet[0].length; column++){
//            boolean anonymizeColumn = false;
//            Hierarchy hierarchy = null; 
//            
//            if((count < qids.length) && (qids[count] == column)){
//                anonymizeColumn = true;
//                hierarchy = quasiIdentifiers.get(column);
//                
//                count++;
//            }
//            
//            if(colNamesType.get(column).contains("int")){
//                for(int line=0; line<columnData.length; line++){
//                    if(anonymizeColumn){
//                        if(rules.containsKey(line) && rules.get(line).containsKey(column)){
//                            columnData[line][column] = rules.get(line).get(column);
//                        }
//                        
//                        if ( !columnData[line].equals("(null)")){
//                            /// compute metric
//                        }
//                    }
//                }
//                
//            }
//            else if(colNamesType.get(column).contains("double")){
//                for(int line=0; line<columnData.length; line++){
//                    if(anonymizeColumn){
//                        if(rules.containsKey(line) && rules.get(line).containsKey(column)){
//                            columnData[line][column] = rules.get(line).get(column);
//                        }
//                        
//                        if ( !columnData[line].equals("(null)")){
//                            // compute metric
//                        }
//                    }
//                }
//            }
//            else{
//               for(int line=0; line<columnData.length; line++){
//                   if(anonymizeColumn){
//                       if(colNamesType.get(column).contains("date")){
//                            if(rules.containsKey(line) && rules.get(line).containsKey(column)){
//                                columnData[line][column] = rules.get(line).get(column);
//                            }
//                            
//                            if ( !columnData[line].equals("(null)")){
//                                // compute metric
//                            }
//                       }
//                       else{
//                            if(rules.containsKey(line) && rules.get(line).containsKey(column)){
//                                columnData[line][column] = rules.get(line).get(column);
//                            }
//                            
//                            if ( !columnData[line].equals("(null)") && !columnData[line].equals("NaN")){
//                                // compute metric
//                            }
//                       }
//                   }
//               } 
//            }
//        }
//        
//        return informationLossMetrics;
//    }
    
    
    public Object[][] exportDataset(String file,Map<Integer, Map<Integer,Object>> rules){
        double [][]dataSet = this.dataset.getDataSet();
        Map <Integer,String> colNamesType = dataset.getColNamesType();
        Map <Integer,String> colNamesPosition = dataset.getColNamesPosition();
        LinkedHashMap linkedHashTemp = null;
        int count = 0;
        Object[][]columnData = null;
        int max;
        
        columnData = new Object[dataSet.length][dataSet[0].length];
        for(int i=0; i< columnData.length; i++){
            for( int j = 0 ; j < this.dataset.getDataColumns() ; j ++ ){
                columnData[i][j] = dataSet[start+i][j];
            }
        }
        
        for(int column=0; column<dataSet[0].length; column++){
            String columnName = colNamesPosition.get(column);
            boolean anonymizeColumn = false;
            Hierarchy hierarchy = null; 
            
            if((count < qids.length) && (qids[count] == column)){
                anonymizeColumn = true;
                hierarchy = quasiIdentifiers.get(column);
                
                count++;
            }
            if(colNamesType.get(column).contains("int")){
                for(int line=0; line<columnData.length; line++){
                    if(anonymizeColumn){
                        
                        if(rules.containsKey(line) && rules.get(line).containsKey(column)){
                            columnData[line][column] = rules.get(line).get(column);
                        }
                        
                        
                       
                        if ( !columnData[line].equals("(null)")){
                            if ( columnData[line][column] instanceof Double) {
                                Double num = (Double)columnData[line][column];
                                columnData[line][column] = num.intValue();
                            }
                            else{
                                columnData[line][column] = columnData[line][column].toString();
                            }
                        }
                    }
                    else{      
                        if ((double) columnData[line][column] == 2147483646.0 || columnData[line][column].equals(Double.NaN)) {
                            columnData[line][column] = "(null)";
                        }
                        else {
                            Double num = (Double)columnData[line][column];
                            columnData[line][column] = num.intValue();
                        }
                    }
                }
            }
            else if(colNamesType.get(column).contains("double")){
                for(int line=0; line<columnData.length; line++){
                    
                    if(anonymizeColumn){
                        
                        if(rules.containsKey(line) && rules.get(line).containsKey(column)){
                            columnData[line][column] = rules.get(line).get(column);
                        }
                        
                        
                        
                        if ( !columnData[line].equals("(null)")){
                            if ( columnData[line][column] instanceof Double) {
                                Double num = (Double)columnData[line][column];
                                columnData[line][column] = num;
                            }
                            else{
                                columnData[line][column] = columnData[line][column].toString();
                            }
                        }
                    }
                    else{
                        if ((double) columnData[line][column] == 2147483646.0 || columnData[line][column].equals(Double.NaN)) {
                            columnData[line][column] = "(null)";
                        }
                        else {
                            // As it is. With a demographic hierarchy, the saved file had the decimals of a column that is not
                            // anonymized cut (73.5 was saved as 73).
                            columnData[line][column] = (Double)columnData[line][column];
                        }
                        
                    }
                }
            }
            else{
                for(int line=0; line<columnData.length; line++){
                    
                    //Double d = (Double)columnData[line][column];
                    //columnData[line][column] = dictionary.getIdToString(d.intValue());
                    
                    if(anonymizeColumn){
                        if(colNamesType.get(column).contains("date")){
//                            amnesia.config.DebugOutput.println("Data date "+columnData[line][column]);
                            Double num = (Double)columnData[line][column];
                            String originalValue = dataset.getDictionary().getIdToString().get(num.intValue());
                            if(originalValue == null){
                                originalValue = HierarchyImplString.getWholeDictionary().getIdToString().get(num.intValue());
                            }
                            
                            if(rules.containsKey(line) && rules.get(line).containsKey(column)){
                                columnData[line][column] = rules.get(line).get(column);
                            }
                            
                         
                        }
                        else{
                            if(rules.containsKey(line) && rules.get(line).containsKey(column)){
                                columnData[line][column] = rules.get(line).get(column);
                            }
//                            Object value = anonymizeValue(columnData[line][column], hierarchy, level);
                           
                            if(columnData[line][column] instanceof String && ((String)columnData[line][column]).equals("(null)")){
                                columnData[line][column] = "(null)";
                            }
                            else{
                                
                                columnData[line][column] = hierarchy.getDictionary().getIdToString().get(((Double)columnData[line][column]).intValue());
                                if(columnData[line][column]==null){
                                    columnData[line][column] = dataset.getDictionary().getIdToString().get(((Double)columnData[line][column]).intValue());
                                }
                                
                                if(columnData[line][column].equals("NaN")){
                                    columnData[line][column] = "(null)";
                                }
                            }
                            
                        }
                    }
                    else{
                       Double num = (Double)columnData[line][column];
                        columnData[line][column] = dataset.getDictionary().getIdToString().get(num.intValue());
                        if(columnData[line][column] == null){
                            
                            columnData[line][column] = HierarchyImplString.getWholeDictionary().getIdToString().get(num.intValue());
                        }
                        if ( ((String)columnData[line][column]).equals("NaN")){
                            columnData[line][column] = "(null)";
                        } 
                    }
                }
            }  
        }
        if(file == null){
            this.dataset.computeInformationLossMetrics(columnData,qids, this.quasiIdentifiers, suppressedValues);
        }
        else{
            this.dataset.export(file, null, columnData,qids, this.quasiIdentifiers, suppressedValues);
        }
        
        return columnData;
    }
    
    
    
    /**
     * export anonymized dataset to file
     * @param file the filename
     * @param anonymized
     */
    public Object[][] exportDataset(String file, boolean anonymized) throws ParseException{
        double [][]dataSet = this.dataset.getDataSet();
        Object[][]columnData = null;
        Map <Integer,String> colNamesType = dataset.getColNamesType();
//        Map <Integer,DictionaryString> dictionary = dataset.getDictionary();
        DictionaryString dictionary = dataset.getDictionary();
        
        columnData = new Object[dataSet.length][dataSet[0].length];
        if (anonymized == false ){
            //write data
            for ( int i = 0 ; i < dataSet.length ; i ++){
                for (int j = 0 ; j <dataSet[i].length  ; j ++){
                    if (colNamesType.get(j).equals("double")){
                        columnData[i][j] =  Double.toString(dataSet[i][j]);
                    }
                    else if (colNamesType.get(j).equals("int")){
                        columnData[i][j] = Integer.toString((int)dataSet[i][j]);
                    }
                    else{
//                        DictionaryString dict = dictionary.get(j);
                        columnData[i][j] = dictionary.getIdToString((int)dataSet[i][j]);
                    }
                }
            }
            this.dataset.export(file, columnData, null ,this.qids, this.quasiIdentifiers , suppressedValues);
        
        }
        else{
            Map <Integer,String> colNamesPosition = null;
//            Map <Integer,DictionaryString> dictionaries = null;
            Object columnName = null;
            colNamesType = dataset.getColNamesType();
            colNamesPosition = dataset.getColNamesPosition();
//            dictionaries = dataset.getDictionary();

            //compute data of first column with line numbers
            for(int i=0; i< dataSet.length; i++){
                for( int j = 0 ; j < colNamesType.size() ; j ++ ){
                    columnData[i][j] = dataSet[start+i][j];
                }
            }

            int count = 0;

            //compute data of columns
            hierarchyLevel = new int[dataSet[0].length];
            for (int i = 0 ; i < hierarchyLevel.length ; i++){
                hierarchyLevel[i] = 0;
            }

            for(int column=0; column<dataSet[0].length; column++){
                columnName = colNamesPosition.get(column);
                boolean anonymizeColumn = false;
                Hierarchy hierarchy = null;
                int level = 0;

                if((count < qids.length) && (qids[count] == column)){
                    anonymizeColumn = true;
                    hierarchy = quasiIdentifiers.get(column);
                    level = transformation[count];
                    count++;
                    hierarchyLevel [column] = level;
                    if(hierarchy != null){ // none after the check of the dataset, whose solution is level 0
                        hierarchy.setLevel(level);
                    }
                }

              for(int line=0; line<columnData.length; line++){
                    columnData[line][column] = exportedValue(dataset, column, columnData[line][column], anonymizeColumn ? hierarchy : null, level);
                }
            }

            if(file == null){
               this.dataset.computeInformationLossMetrics(columnData,qids, this.quasiIdentifiers, suppressedValues);
            }
            else{
                this.dataset.export(file, null, columnData,qids, this.quasiIdentifiers, suppressedValues);
            }
        }
        
        return columnData;
    }
    
    /**
     * A value of a table as it is exported. The anonymization rules use it too, so that rules and
     * exports cannot differ.
     */
    public static Object exportedValue(Data dataset, int column, Object value, Hierarchy hierarchy, int level) throws ParseException{
        String type = dataset.getColNamesType().get(column);
        boolean anonymize = hierarchy != null && level > 0;
        if(type.contains("int")){
            if(anonymize){
                value = anonymizeValue(value, hierarchy, level);
                return hierarchy.getHierarchyType().equals("range") ? value.toString() : (Object)((Double)value).intValue();
            }
            return (double) value == 2147483646.0 ? "(null)" : (Object)((Double)value).intValue();
        }
        else if(type.contains("double")){
            if(anonymize){
                value = anonymizeValue(value, hierarchy, level);
            }
            if(value.equals(Double.NaN)){
                value = "(null)";
            }
            return anonymize && hierarchy.getHierarchyType().equals("range") ? value.toString() : value;
        }
        if(anonymize){
            if(type.contains("date")){
                return anonymizeValue(dataset.getDictionary().getIdToString(((Double)value).intValue()), hierarchy, level);
            }
            value = anonymizeValue(value, hierarchy, level);
            String text = hierarchy.getDictionary().getIdToString().get(((Double)value).intValue());
            return text != null ? text : dataset.getDictionary().getIdToString().get(((Double)value).intValue());
        }
        String text = dataset.getDictionary().getIdToString().get(((Double)value).intValue());
        if(text == null){
            text = HierarchyImplString.getWholeDictionary().getIdToString().get(((Double)value).intValue());
        }
        return text.equals("NaN") ? "(null)" : text;
    }

    /**
     * Anonymizes value based on an hierarchy to a specific level
     * @param value the value to be anonymized
     * @param h the hierarchy to be used
     * @param level the level of the hierarchy of the anonymized value
     * @return the anonymized value
     */
    private static Object anonymizeValue(Object value, Hierarchy h, int level) throws ParseException{
        Object anonymizedValue = value;
//        amnesia.config.DebugOutput.println("level "+level+" heirarchy "+h.getName()+"value "+value);
        for(int i=0; i<level; i++){
            h.setLevel(i);
            if(h.getHierarchyType().equals("range")){
                if(h.getNodesType().equals("double") ||  h.getNodesType().equals("int")){
                    if ( i ==0 ){
                        amnesia.config.DebugOutput.println("Value "+value+" i="+i);
                        if ( (double) value == 2147483646.0 ||  value.equals(Double.NaN)){
                            anonymizedValue = h.getParent(new RangeDouble(Double.NaN,Double.NaN));
                        }
                        else{
                            
                            anonymizedValue = h.getParent((Double)anonymizedValue);
                        }    
                    }
                    else{
                        anonymizedValue = h.getParent(anonymizedValue);
                    }
                }
                else if (h.getNodesType().equals("date") ){
                    Date d = null;
                    RangeDate rd = null;
                    if (!value.toString().contains("-")){
                         if (value.toString().equals("NaN")){
                            d = null;
                        }
                        else{
                            d = getDateFromString(value.toString());
                        }    
                    }
                    else{
                        rd = (RangeDate) value;
                    }
                    //amnesia.config.DebugOutput.println("rowValue = " + rowValue +"\tdate = " + d.toString());
                    ////////////////////////////////////////////////
                    if (d != null){
                        if ( i ==0 ){
                            //amnesia.config.DebugOutput.println("mpika");
                            if ( d == null){
                                //amnesia.config.DebugOutput.println("mpika2222");
                                Map<Integer, ArrayList<RangeDate>> x = h.getAllParents();
                                ArrayList<RangeDate> newList = x.get(x.size()-1);
                                anonymizedValue = h.getParent(new RangeDate(null,null));
                            }
                            else{
                                //amnesia.config.DebugOutput.println("mpika3333");
                                //amnesia.config.DebugOutput.println("edwwwwwwwwwwwwwwwww = " + d.toString());
                                anonymizedValue = h.getParent(d);
                            }    
                        }
                        else{
                            //amnesia.config.DebugOutput.println("mpika222222222222");
                            anonymizedValue = h.getParent(anonymizedValue);
                        }
                    }
                    else{
                        if ( i ==0 ){
                            //amnesia.config.DebugOutput.println("mpika");
                            if ( rd == null){
                                //amnesia.config.DebugOutput.println("mpika2222");
                                Map<Integer, ArrayList<RangeDate>> x = h.getAllParents();
                                ArrayList<RangeDate> newList = x.get(x.size()-1);
                                anonymizedValue = h.getParent(new RangeDate(null,null));
                            }
                            else{
                                //amnesia.config.DebugOutput.println("mpika3333");
                               // amnesia.config.DebugOutput.println("edwwwwwwwwwwwwwwwww = " + rd.toString());
                                anonymizedValue = h.getParent(rd);
                            }    
                        }
                        else{
                            //amnesia.config.DebugOutput.println("mpika222222222222");
                            anonymizedValue = h.getParent(anonymizedValue);
                        }
                    }
                }
            }
            else{
                if ( value instanceof Double){ //|| value.toString().equals("NaN") ){
                    if ( ((double) value == 2147483646.0 ||  value.equals(Double.NaN)) && level == 0){
                        return "(null)";
                    }
                    else{
                        anonymizedValue = h.getParent(anonymizedValue);
                    }
                }
                else if (value instanceof String){
                    if ( ((String)value).equals("NaN") && level == 0 ){
                        return "(null)";
                    }
                    else{
                        anonymizedValue = h.getParent(anonymizedValue);
                    }
                }
            }
        }
        if(h.getHierarchyType().equals("range")){
            if(h.getNodesType().equals("date")) {
                RangeDate rd = (RangeDate)anonymizedValue;
                
               
                int translateLevel =  h.translateDateViaLevel(h.getHeight()-level);
                anonymizedValue = rd.dateToString(translateLevel);

            }
        }
        
        return anonymizedValue;
    }
    
     public static Date getDateFromString(String tmstmp) throws ParseException{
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
     
    /**
     * Anonymizes with imported rules: the page that is shown, or with a file the whole dataset.
     */
    public ImportedRules anonymizeWithImportedRules(Map<String, Map<String, String>> rules, String file) {
        ImportedRules imported = new ImportedRules(rules, dataset);
        int total = dataset.getDataLenght();
        if(file == null){
            length = Math.max(0, Math.min(length, total - start));
            dataAnon = new ArrayList<LinkedHashMap>();
            for(Object[] record : imported.anonymize(start, start + length)){
                LinkedHashMap row = new LinkedHashMap<>();
                for(int column=0; column<record.length; column++){
                    row.put(dataset.getColumnByPosition(column), record[column]);
                }
                dataAnon.add(row);
            }
        }
        else if(dataset instanceof DiskData){
            int step = 100000;
            for(int from=0; from<total; from+=step){
                ((DiskData) dataset).export(file, null, imported.anonymize(from, Math.min(from + step, total)), qids, quasiIdentifiers, suppressedValues, from == 0);
            }
        }
        else{
            dataset.export(file, null, imported.anonymize(0, total), qids, quasiIdentifiers, suppressedValues);
        }
        return imported;
    }

    /**
     * adjust scrolling to both tables
     */
    public void setQuasiIdentifiers(Map<Integer, Hierarchy> quasiIdentifiers) {
        this.quasiIdentifiers = quasiIdentifiers;
        qids = new int[this.quasiIdentifiers.keySet().size()];
        int i = 0;
        
        for(Integer column : this.quasiIdentifiers.keySet()){
            qids[i] = column;
            i++;
        }
    }
    
    public boolean isAnonymizedTableRendered() {
        return anonymizedTableRendered;
    }
    
    
    public void setSuppressedValues(Map<Integer, Set<String>> _suppressedValues) {
        this.suppressedValues = _suppressedValues;
    }

    public int[] getHierarchyLevel() {
        return hierarchyLevel;
    }

    public ArrayList<LinkedHashMap> getDataAnon() {
        return dataAnon;
    }

    
    public String getSelectedAttrName() {
        return selectedAttrName;
    }

    public Map<String, Set<String>> getToSuppressJson() {
        return toSuppressJson;
    }

    public int getRecordsTotal() {
        return recordsTotal;
    }

    public int getRecordsFiltered() {
        return recordsFiltered;
    }

    public ArrayList<LinkedHashMap> getDataOriginal() {
        return dataOriginal;
    }

    public void setDataOriginal(ArrayList<LinkedHashMap> dataOriginal) {
        if(this.dataOriginal!=null){
            this.dataOriginal.clear();
        }
        this.dataOriginal = new ArrayList(dataOriginal);
    }
    
}
