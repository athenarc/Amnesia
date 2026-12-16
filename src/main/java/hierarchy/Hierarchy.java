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
package hierarchy;

import exceptions.LimitException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import data.Data;
import dictionary.DictionaryString;
import graph.Graph;
import hierarchy.ranges.RangeDouble;
import java.util.Date;

/**
 * Interface of the hierarchy
 * @author jimakos
 * @param <T>
 */
public interface Hierarchy <T> {
    public int[][] getHierarchy();
    public void setHierarchy();
    public void setDictionaryData(DictionaryString dict);
    public int getHierarchyLength();
    public void print();
    
    public void load() throws LimitException;
    public void loadJson() throws LimitException;
    public List<T> getChildren(T parent);
    public Integer getLevel(T node);
    public Integer getLevel(double nodeId);
    
    public String getNodesType();
    public T getParent(T node);
    public T getParent(T node, int ti);
    public void setLevel(int l);
    public void setpLevel(int ti,int l);
//    public List<T> getSiblings(T node);
    public T getRoot();
    public String getName();
    public Map<Integer, ArrayList<T>> getAllParents();
    public void export(String file);
    public void exportJson(String file);
    public void findAllParents();
    public boolean contains(T o);

    public Integer getHeight();
//    public void setHierachyType(String type);
    public String getHierarchyType();
    
    public void add(T newObj, T parent) throws LimitException;
    public void clear();
    public void createLevelsMap();
    public void clearAprioriStructures();
    public void edit(T oldValue, T newValue);
    public Map<Integer, Set<T>> remove(T obj);
    public Map<Integer,Set<T>> dragAndDrop(T firstObj,T lastObj);
    public Map<Integer,Set<T>> BFS(T firstnode,T lastNode);
    public boolean checkExistance(Double d);
    
    public void computeWeights(Data dataset, String column);
    public Integer getWeight(T node);
    public Integer getWeight(double nodeId);
    public int getLevelSize(int level);
    
    public void autogenerate() throws LimitException;
    
    public T checkColumn(int column, Data dataset);
    public DictionaryString getDictionary();
    public DictionaryString getDictionaryData();
    
    public boolean validCheck(String parsePoint);
    public void transformParents();
    public  Map<Integer,Integer> getParentsInteger();
    public T getParent(Double d);
    public T getParent(Date d); 
    public double getParentId(double d); 
    public Set<Double> getChildrenIds(double d);
    public void buildDictionary(DictionaryString dictionary);
    public List<Integer> getNodeIdsInLevel(int level);
    public List<T> getNodesInLevel(int level);
    public void setNodesType(String nodesType);
    public int findAllChildren(T node, int sum, boolean onlyLeaves);
    public Map<Integer,Set<T>> getLeafNodesAndParents();
    public String getInputFile();
    
    public void syncDictionaries(Integer column, Data data);
    public Graph getGraph(String node,int level);
    
    public String checkHier(Data d,int col);
    public int translateDateViaLevel(int level);
    public int findCommonHeight(Double n1, Double n2);
    public Double findCommon(Double n1, Double n2);
    
    // Demographic
    public T getParent(Double v, Integer k);
    public Integer getPopulation(double v);
    public Integer getPopulation(T rd);
}
