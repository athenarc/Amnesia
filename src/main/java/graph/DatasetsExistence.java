/*
 * To change this license header, choose License Headers in Project Properties.
 * To change this template file, choose Tools | Templates
 * and open the template in the editor.
 */
package graph;

import com.fasterxml.jackson.annotation.JsonView;
import data.Data;
import data.DiskData;
import jsoninterface.View;

/**
 *
 * @author jimakos
 */
public class DatasetsExistence {
//    @JsonView(View.DatasetsExists.class)
    private String anonExists = null;
   // @JsonView(View.DatasetsExists.class)
    private String originalExists = null;
    
    private String algorithm = null;
    
    private String isDiskData = null;

    /** What the anonymized dataset is: "solution" (of the graph), "algorithm" (one that gives a single result), "check" (of the dataset, applied) or "rules" (imported). */
    private String result = null;

    /** The levels of the solution that was chosen in the graph, as its node shows them: "1,0,2". */
    private String solution = null;

    /** The columns of the levels of the solution, in their order. */
    private java.util.List<String> solutionColumns = null;

    /** There is a graph of solutions to choose from. */
    private boolean graph = false;
    
    public DatasetsExistence(){
    
    }
    
    public DatasetsExistence(String _anonExists, String _originalExists){
        anonExists = _anonExists;
        originalExists = _originalExists;
    }

    public String getAnonExists() {
        return anonExists;
    }

    public void setAnonExists(String anonExists) {
        this.anonExists = anonExists;
    }
    
    public String getDiskData(){
        return this.isDiskData;
    }

    public String getOriginalExists() {
        return originalExists;
    }
    
    public String getAlgorithm(){
        return this.algorithm;
    }

    public void setOriginalExists(String originalExists) {
        this.originalExists = originalExists;
    }
    
    public void setAlgorithm(String algo){
        this.algorithm = algo;
    }
    
    public String getResult(){
        return this.result;
    }

    public void setResult(String result){
        this.result = result;
    }

    public String getSolution(){
        return this.solution;
    }

    public java.util.List<String> getSolutionColumns(){
        return this.solutionColumns;
    }

    public void setSolution(String solution, java.util.List<String> columns){
        this.solution = solution;
        this.solutionColumns = columns;
    }

    public boolean isGraph(){
        return this.graph;
    }

    public void setGraph(boolean graph){
        this.graph = graph;
    }

    public void setDiskData(Data data){
        this.isDiskData = data instanceof DiskData ? "true" : "false";
    }

    
}
