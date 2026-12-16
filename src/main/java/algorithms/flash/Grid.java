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
package algorithms.flash;

import java.util.Arrays;
import java.util.Set;

/**
 *
 * @author serafeim
 */

public class Grid {
    private  int[] qidColumns;
    private  int size;
    private  GridNode[][] layers;
    
    
   
    public Grid(final int[] qiC,  GridNode[][] l,  int nN) {
        this.qidColumns = qiC;
        this.size = nN;
        this.layers = l;
        
    }
    
       
    
    public GridNode getLowest() {
        int i=0;
        while(i<layers.length){
            if (layers[i].length==1){
                return layers[i][0];
            } 
            else if (layers[i].length > 1) {
                throw new RuntimeException("A lot of lowest nodes!");
            }
            i++;
        }
        throw new RuntimeException("Empty Grid!");
    }
    
    
    public int getSize() {
        return size;
    }
    
    public GridNode[][] getLayers() {
        return layers;
    }
    
    
    
    
    
    public GridNode getHighest() {
        int i=0;
        
        while(i>=0){
            if (layers[i].length==1){
                return layers[i][0];
            } else if (layers[i].length > 1) {
                throw new RuntimeException("A lot of highest nodes!");
            }
            i--;
        }
        throw new RuntimeException("Empty Grid!");
        
    }

    
    public void setTagDownwards(GridNode node) {
        node.tag();
        for(GridNode predecessor : node.getBottomNodes()){
            setTagDownwards(predecessor);
        }
    }
      
    
    public void setTagUpwards(GridNode node, Set<GridNode> resultset) {
        
        node.tag();
        resultset.add(node);
        for(GridNode successor : node.getTopNodes()){
            setTagUpwards(successor, resultset);
        }
    }
    
    public void print(){
        amnesia.config.DebugOutput.println("Lattice for columns : " + Arrays.toString(this.qidColumns));
        for(int i = 0; i<layers.length; i++){
            amnesia.config.DebugOutput.println("level " + i);
            for(int j = 0; j<layers[i].length; j++){
                amnesia.config.DebugOutput.println(layers[i][j] + " " + layers[i][j].isTagged());
            }
            amnesia.config.DebugOutput.println();
        }
    }
    
    public int getHeight(){
        return layers.length;
    }

    public int[] getQidColumns() {
        return qidColumns;
    }
    
}