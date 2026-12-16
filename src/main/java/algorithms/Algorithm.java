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
package algorithms;

import java.util.List;
import java.util.Map;
import java.util.Set;
import algorithms.flash.GridNode;
import data.Data;
import graph.Graph;
import hierarchy.Hierarchy;

/**
 * Algorithm Interface 
 */

public interface Algorithm {
    
    public void setDataset(Data dataset);
    public void setHierarchies(Map<Integer, Hierarchy> hierarchies);
    public void setArguments(Map<String, Integer> arguments);
    public void anonymize();
    public Object getResultSet();
    public Graph getLattice();
    public boolean isAnonymousResult(GridNode node);
    
}
