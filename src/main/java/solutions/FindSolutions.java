/*
 * To change this license header, choose License Headers in Project Properties.
 * To change this template file, choose Tools | Templates
 * and open the template in the editor.
 */
package solutions;

import algorithms.flash.GridNode;
import com.fasterxml.jackson.annotation.JsonView;
import data.Data;
import dictionary.DictionaryString;
import hierarchy.Hierarchy;
import hierarchy.ranges.RangeDate;
import hierarchy.ranges.RangeDouble;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import jsoninterface.View;
import solutions.SolutionStatistics.SolutionAnonValues;

/**
 *
 * @author jimakos
 */
public class FindSolutions {
    private Data dataset = null;
    @JsonView(View.Solutions.class)
    private final Map<SolutionHeader, SolutionStatistics> solutionStatistics = new LinkedHashMap<>();
    Map<SolutionHeader, Integer> nonAnonymizedCount = new LinkedHashMap<>();
    Map<SolutionHeader, Set<String>> nonAnonymousValues = new HashMap<>();
    Map<Integer, Hierarchy> quasiIdentifiers = null;
    String node = null;
    int[] qids = null;
    Map<Integer, Set<String>> toSuppress;
    
    
    public FindSolutions(Data _dataset, Map<Integer, Hierarchy> _quasiIdentifiers, String _node, int[] _qids, Map<Integer, Set<String>> _toSuppress) throws ParseException{
        dataset = _dataset;
        quasiIdentifiers = _quasiIdentifiers;
        node = _node;
        qids = _qids;
        toSuppress = _toSuppress;
        
        int[] transformation = null;

        
        if ( node != null){
            if (node.contains(",")){
                String[]temp = node.split(",");
                transformation = new int[temp.length];
                for ( int i = 0 ; i < temp.length ; i ++){
                    transformation[i] = Integer.parseInt(temp[i]);
                }
            }
            else{
                transformation = new int[1];
                transformation[0] = Integer.parseInt(node);
            }
        }
        
        //amnesia.config.DebugOutput.println("nodeeeeeeeeeeeeeeeeee = " + node);
         
       //transf = ((LatticeNode)node).getTransformation();
        
        //find statistics for eveery single QI

        
        if(qids.length > 1){ 
            for(int i=0; i<qids.length; i++){
                int[] curQids = new int[1];
                curQids[0] = qids[i];
                //anonymizeTuples(transformation, curQids, i);
                anonymizeTuplesOneQuasi(transformation, qids, i,curQids);
            }
        }
        
        
        
        

        anonymizeTuples(transformation, qids, 0);
        
        /*amnesia.config.DebugOutput.println("suppressssssssssssssssssssssssssss");
        if (toSuppress != null){
        for (Map.Entry<Integer, Set<String>> entry : toSuppress.entrySet()) {
            amnesia.config.DebugOutput.println(entry.getKey()+" : "+entry.getValue().toString());
        }}*/
        
        
        //this.print();
        
    }

    public Map<SolutionHeader, SolutionStatistics> getSolutionStatistics() {
        return solutionStatistics;
    }
    
    
    private void anonymizeTuplesOneQuasi(int[] transformation, int[] qids, int whichQid, int []specificQid) throws ParseException{
//        amnesia.config.DebugOutput.println("\ntransf : " + Arrays.toString(transformation) + " qids : " + Arrays.toString(qids));
        double [][]dataSet = dataset.getDataSet();
        int length = dataSet.length;
        Map <Integer,String> colNamesType = null;
        Map <Integer,String> colNamesPosition = null;
//        Map <Integer,DictionaryString> dictionaries = null;
        DictionaryString dictionary = null;
        String columnName = null;
        SolutionHeader header;
        SolutionStatistics statistics;
        
        
        colNamesType = dataset.getColNamesType();
        colNamesPosition = dataset.getColNamesPosition();
//        dictionaries = dataset.getDictionary();
        dictionary = dataset.getDictionary();
        
        //amnesia.config.DebugOutput.println("whichQiddddddddddddddddddddd = " + whichQid);
        

//        Map<String, Double> tempFreq = new HashMap<>();
        header = new SolutionHeader(specificQid, transformation, this.dataset);
        statistics = new SolutionStatistics(this.dataset.getDataLenght(),colNamesType);

        
        for(int line=0; line<length; line++){
            int count = 0;
            int j = 0;
            
            Object data[] = new Object[qids.length];
            
            for(int column=0; column<dataSet[0].length; column++){
                
                //amnesia.config.DebugOutput.println("dataSet[0].length = " + dataSet[0].length + "\tcolumn = " +column);
                //amnesia.config.DebugOutput.println(" dataSet[line][column] = " +  dataSet[line][column]);
                        
                columnName = colNamesPosition.get(column);
                boolean anonymizeColumn = false;
                Hierarchy hierarchy = null;
                int level = 0;
                
                if((count < qids.length) && (qids[count] == column)){
                    anonymizeColumn = true;
                    hierarchy = quasiIdentifiers.get(column);
                    level = (qids.length > 1) ? transformation[count] : transformation[whichQid];
                    
                    count++;
                }
                else{
                    continue;
                }
                
                if(colNamesType.get(column).contains("int")){
                    
                    data[j] = dataSet[line][column];
                    if(anonymizeColumn && level > 0){
                        data[j] = anonymizeValue(data[j], hierarchy, level);
                    }
                    
                    if(data[j] instanceof Double){
                        data[j] = ((Double)data[j]).intValue();
                    }
                    j++;
                }
                else if(colNamesType.get(column).contains("double")){
                    
                    data[j] = (double)dataSet[line][column];
                    if(anonymizeColumn && level > 0){
                        data[j] = anonymizeValue(data[j], hierarchy, level);
                    }
                    j++;
                }
                else{

                    
                    data[j] = dictionary.getIdToString((int)dataSet[line][column]);
                    
                    if(anonymizeColumn && level > 0){
                        if(colNamesType.get(column).contains("date")){
                            data[j] = anonymizeValue(dictionary.getIdToString((int)dataSet[line][column]), hierarchy, level);
                        }
                        else{
                            data[j] = (double)dataSet[line][column];
                            Double tempValue = (Double) anonymizeValue(data[j], hierarchy, level);
                            String originalValue = hierarchy.getDictionary().getIdToString(tempValue.intValue());
                            if(originalValue == null){
                                data[j] = hierarchy.getDictionaryData().getIdToString(tempValue.intValue());
                            }
                            else{
                                data[j] = originalValue;
                            }
                        }
                    }
                    j++;
                }
            }
            //////////////////////////////////important
            // Missing values are called as in the exported table.
            for(int v=0; v<data.length; v++){
                if(data[v] != null && transformationLevel(transformation, qids, v, whichQid) == 0
                        && (data[v].equals(2147483646) || data[v].equals(2147483646.0) || data[v].equals(Double.NaN) || data[v].equals("NaN"))){
                    data[v] = "(null)";
                }
            }
            //if values are not suppressed add to statistics
            if(!isSuppressed(data, whichQid)){
                //statistics.add(data);
                Object data1[] = new Object[1];
                data1[0] = data[whichQid];
                statistics.add(data1);
            }
            
        }
        
        
        /*amnesia.config.DebugOutput.println("header = " + header  + "\t statistics = " + statistics);
        for (Map.Entry<SolutionAnonValues, Integer> entry : statistics.details.entrySet()) {
            amnesia.config.DebugOutput.println("key = " + entry.getKey() +"\tvalue = " + entry.getValue());
        }*/
        
        this.solutionStatistics.put(header, statistics);
    }
    
    
    
    
    private void anonymizeTuples(int[] transformation, int[] qids, int whichQid) throws ParseException{
//        amnesia.config.DebugOutput.println("\ntransf : " + Arrays.toString(transformation) + " qids : " + Arrays.toString(qids));
        double [][]dataSet = dataset.getDataSet();
        int length = dataSet.length;
        Map <Integer,String> colNamesType = null;
        Map <Integer,String> colNamesPosition = null;
//        Map <Integer,DictionaryString> dictionaries = null;
        DictionaryString dictionary = null;
        String columnName = null;
        SolutionHeader header;
        SolutionStatistics statistics;
        
        
        colNamesType = dataset.getColNamesType();
        colNamesPosition = dataset.getColNamesPosition();
//        dictionaries = dataset.getDictionary();
        dictionary = dataset.getDictionary();
        
        //amnesia.config.DebugOutput.println("whichQiddddddddddddddddddddd = " + whichQid);
        

//        Map<String, Double> tempFreq = new HashMap<>();
        header = new SolutionHeader(qids, transformation, this.dataset);
        statistics = new SolutionStatistics(this.dataset.getDataLenght(),colNamesType);

        
        for(int line=0; line<length; line++){
            int count = 0;
            int j = 0;
            
            Object data[] = new Object[qids.length];
            
            for(int column=0; column<dataSet[0].length; column++){
                
                //amnesia.config.DebugOutput.println("dataSet[0].length = " + dataSet[0].length + "\tcolumn = " +column);
                //amnesia.config.DebugOutput.println(" dataSet[line][column] = " +  dataSet[line][column]);
                        
                columnName = colNamesPosition.get(column);
                boolean anonymizeColumn = false;
                Hierarchy hierarchy = null;
                int level = 0;
                
                if((count < qids.length) && (qids[count] == column)){
                    anonymizeColumn = true;
                    hierarchy = quasiIdentifiers.get(column);
                    level = (qids.length > 1) ? transformation[count] : transformation[whichQid];
                    
                    count++;
                }
                else{
                    continue;
                }
                
                if(colNamesType.get(column).contains("int")){
                    
                    data[j] = dataSet[line][column];
                    if(anonymizeColumn && level > 0){
                        data[j] = anonymizeValue(data[j], hierarchy, level);
                    }
                    
                    if(data[j] instanceof Double){
                        data[j] = ((Double)data[j]).intValue();
                    }
                    j++;
                }
                else if(colNamesType.get(column).contains("double")){
                    
                    data[j] = (double)dataSet[line][column];
                    if(anonymizeColumn && level > 0){
                        data[j] = anonymizeValue(data[j], hierarchy, level);
                    }
                    j++;
                }
                else{
//                    DictionaryString dictionary = dictionaries.get(column);
                    
                    data[j] = dictionary.getIdToString((int)dataSet[line][column]);
                   
                    if(anonymizeColumn && level > 0){
                        if(colNamesType.get(column).contains("date")){
                            data[j] = anonymizeValue(dictionary.getIdToString((int)dataSet[line][column]), hierarchy, level);
                        }
                        else{
                            data[j] = (double)dataSet[line][column];
                            Double tempValue = (Double) anonymizeValue(data[j], hierarchy, level);
                            String originalValue = hierarchy.getDictionary().getIdToString(tempValue.intValue());
                            if(originalValue == null){
                                data[j] = hierarchy.getDictionaryData().getIdToString(tempValue.intValue());
                            }
                            else{
                                data[j] = originalValue;
                            }
                        }
                        
                    }
                    j++;
                }
            }
            //////////////////////////////////important
            // Missing values are called as in the exported table.
            for(int v=0; v<data.length; v++){
                if(data[v] != null && transformationLevel(transformation, qids, v, whichQid) == 0
                        && (data[v].equals(2147483646) || data[v].equals(2147483646.0) || data[v].equals(Double.NaN) || data[v].equals("NaN"))){
                    data[v] = "(null)";
                }
            }
            //if values are not suppressed add to statistics
            if(!isSuppressed(data, whichQid)){
                statistics.add(data);
            }
            
        }
        
        // amnesia.config.DebugOutput.println("header = " + header  + "\t statistics = " + statistics);
        /*amnesia.config.DebugOutput.println("header = " + header  + "\t statistics = " + statistics);
        for (Map.Entry<SolutionAnonValues, Integer> entry : statistics.details.entrySet()) {
            amnesia.config.DebugOutput.println("key = " + entry.getKey() +"\tvalue = " + entry.getValue());
        }*/
        
        this.solutionStatistics.put(header, statistics);
    }
    
    
    
    private Object anonymizeValue(Object value, Hierarchy h, int level) throws ParseException{
        Object anonymizedValue = value;
        
        for(int i=0; i<level; i++){
            h.setLevel(i);
            if(h.getHierarchyType().equals("range")){
                if(h.getNodesType().equals("double") ||  h.getNodesType().equals("int")){
                    if ( i ==0 ){
                        if ( (double) value == 2147483646.0 ||  value.equals(Double.NaN)){
                            anonymizedValue = h.getParent(new RangeDouble(Double.NaN,Double.NaN));
                        }
                        else{
                             //amnesia.config.DebugOutput.println("valueeeeeeeeeeeeeeeee = " +  anonymizedValue);
                            anonymizedValue = h.getParent((Double)anonymizedValue);
                            //amnesia.config.DebugOutput.println("afterrrrrrrrrrrrrrrrrrrrrr = " +  anonymizedValue);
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
                                if ( d.equals(Double.NaN)){
                                    //amnesia.config.DebugOutput.println("mpika2222");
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
                    //amnesia.config.DebugOutput.println("value = " + value + "\t i = " + i + "\tlevel = " + level);
                    if ( level == 0 ){
                        if ( (double) value == 2147483646.0 ||  value.equals(Double.NaN)){
                            return "(null)";
                        }
                        else{
                            anonymizedValue = h.getParent(anonymizedValue);
                        }
                    }
                    else{
                        anonymizedValue = h.getParent(anonymizedValue);
                    }
                }
                else if (value instanceof String){
                    if ( level == 0 ){
                        if ( (double) value == 2147483646.0 ||  value.equals(Double.NaN)){
                            return "(null)";
                        }
                        else{
                            anonymizedValue = h.getParent(anonymizedValue);
                        }
                    }
                    else{
                        anonymizedValue = h.getParent(anonymizedValue);
                    }
                    /*if ( level == 0 ){
                        if ( ((String)value).equals("NaN")){
                            return "(null)";
                        }
                        else{
                            anonymizedValue = h.getParent(anonymizedValue);
                        }
                    }
                    else{
                        anonymizedValue = h.getParent(anonymizedValue);
                    }*/
                }
                
            }
        
        }
        
        if(h.getHierarchyType().equals("range")){
            if(h.getNodesType().equals("date")) {
                RangeDate rd = (RangeDate)anonymizedValue;
                /*if (level == 3){
                    anonymizedValue = rd.dateToString(0);
                }
                else if (level == 2){
                    anonymizedValue = rd.dateToString(1);
                }
                else if (level == 1){
                    anonymizedValue = rd.dateToString(2);
                }*/
                
                int translateLevel = h.translateDateViaLevel(h.getHeight()-level);
                anonymizedValue = rd.dateToString(translateLevel);

            }
        }
        
        
        return anonymizedValue;
    }
    
    public Date getDateFromString(String tmstmp) throws ParseException{
        Date d = null;
        SimpleDateFormat sf = null;
        
        sf = new SimpleDateFormat("dd/MM/yyyy");
        d = sf.parse(tmstmp);
                   
        return d;
    }
    
    
    private void print() {
        
        amnesia.config.DebugOutput.println("printttttttttttttttt");
        
        for(SolutionHeader header : this.solutionStatistics.keySet()){

            SolutionStatistics stats = this.solutionStatistics.get(header);
            
            //if there are too many distinct values, do not plot this chart


            stats.sort();
            
            //amnesia.config.DebugOutput.println("stats = " + stats.getKeyset());
            
            
            Set<String> setAnon = new HashSet<>();
            
            int count = 0;
            //amnesia.config.DebugOutput.println("printtttttttttttttt2222222");
            for(SolutionAnonValues values : stats.getKeyset()){
                
               // amnesia.config.DebugOutput.println("printtttttttttttttt33333");
                
                //if support is less than k, values can be suppressed
                if(stats.getSupport(values) < 5){/////////////////////////////// edw anti gia 5 to k
                    count += stats.getSupport(values);
                    setAnon.add(values.toString());
                }
                
            
                    SolutionAnonValues anonValues = values.putNUllValues();
                    //data.addValue(stats.getPercentage(values), values, header);
                    //data.addValue(stats.getPercentage(values), anonValues, header);
                    //amnesia.config.DebugOutput.println("Statts = " + stats.getPercentage(values) + "/t values = " + anonValues +  "\t header = " +header );

            }
            
            //amnesia.config.DebugOutput.println("printtttttttttttttt44444");
            
            //store counter and set of non-anonymized values
            if(count != 0){
                this.nonAnonymizedCount.put(header, count);
                nonAnonymousValues.put(header, setAnon);
            }
        }
        //return data;
    }
    
    /*public void updateChart(Map<SolutionHeader, SolutionStatistics> updatededStatistics){
        this.statistics = updatededStatistics;
        this.nonAnonymizedCount.clear();
        this.nonAnonymousValues.clear();
        remove(suppressPanel);
        initializeSuppressPanel();
        this.messageLabel.setText(null);
        this.messageLabel.repaint();
        this.drawCharts();
    }*/
    
    
    
    /*private Object anonymizeValue(Object value, Hierarchy h, int level){
        
        Object anonymizedValue = value;
        
        for(int i=0; i<level; i++){
            if(h.getHierarchyType().equals("range") && i==0){
                anonymizedValue = h.getParent((Double)anonymizedValue);
            }
            else{
                anonymizedValue = h.getParent(anonymizedValue);
            }
        }
        
        return anonymizedValue;
    }*/

    class ValueComparator implements Comparator {
        
        Map map;
        
        public ValueComparator(Map map) {
            this.map = map;
        }
        
        @Override
        public int compare(Object keyA, Object keyB) {
            Comparable valueA = (Comparable) map.get(keyA);
            Comparable valueB = (Comparable) map.get(keyB);
            return valueB.compareTo(valueA);
        }
    }
    
    private boolean isSuppressed(Object[] data, int whichQid){
        
        if(data.length == 1){
            Set<String> suppressed = this.toSuppress.get(qids[whichQid]);
            if(suppressed != null && suppressed.contains(Arrays.toString(data))){
                return true;
            }
        }
        else{
            Object[] checkArr = new Object[1];
            
            //check for each and every qid if is suppressed
            for(int i=0; i<qids.length; i++){
                Set<String> suppressed = this.toSuppress.get(qids[i]);
                if(suppressed != null){
                    checkArr[0] = data[i];
                    if(suppressed.contains(Arrays.toString(checkArr)))
                        return true;
                }
            }
            
            //check for all qids combined
            Set<String> suppressed = this.toSuppress.get(-1);
            if(suppressed != null){
                if(suppressed.contains(Arrays.toString(data))){
                    return true;
                }
            }
        }
        return false;
    }
    
    private static int transformationLevel(int[] transformation, int[] qids, int position, int whichQid){
        return qids.length > 1 ? transformation[position] : transformation[whichQid];
    }
}
