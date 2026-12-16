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
package algorithms.parallelflash;

import algorithms.flash.*;
import java.util.Arrays;
import java.util.Comparator;

/**
 *
 * @author jimakos
 */
public class Sorting {
    private final int[] maxLevels;
    private final int[][] distinctValues;

    public Sorting (int[] maxLevels, int[][] distinctValues ){
        this.maxLevels = maxLevels;
        this.distinctValues = distinctValues;
    }
    
    public GridNode[] sort(GridNode[] nodes){
        if ( nodes.length > 1){
            Arrays.sort(nodes, new LatticeNodeComparator());
        }
        
        return nodes;
    }
    
    class LatticeNodeComparator implements Comparator<GridNode>{

        @Override
        public int compare(GridNode n1, GridNode n2) {
            
            if(n1.getLayer() < n2.getLayer()){
                return -1;
            }
            else if(n1.getLayer() > n2.getLayer()){
                return 1;
            }
            else{
                if(n1.getAvgGeneralization(maxLevels) < n2.getAvgGeneralization(maxLevels)){
                    return -1;
                }
                else if(n1.getAvgGeneralization(maxLevels) > n2.getAvgGeneralization(maxLevels)){
                    return 1;
                }
                else{
                    if(n1.getDistinctValuesAvgGen(distinctValues) < n2.getDistinctValuesAvgGen(distinctValues)){
                        return -1;
                    }
                    else if(n1.getDistinctValuesAvgGen(distinctValues) > n2.getDistinctValuesAvgGen(distinctValues)){
                        return 1;
                    }
                }
            }
            return 0;
        }
        
    }
    
}
