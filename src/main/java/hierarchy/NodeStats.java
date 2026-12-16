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

/**
 * Class keeping stats for hierarchy nodes
 * @author serafeim
 */
public class NodeStats {
    /**
     * level of the node
     */
    public int level;
    
    /**
     * weight of hierarchy node (number of times present in the dataset) 
     */
    public int weight; 

    public NodeStats(int l){
        level = l;
        weight = 0;
    }

    public void setWeight(int w){
        this.weight = w;
    }

    public void setLevel(int l){
        this.level = l;
    }

    public int getWeight(){
        return this.weight;
    }

    public int getLevel(){
        return this.level;
    }
    
}
