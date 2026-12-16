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

import java.util.Arrays;

/**
 *
 * @author serafeim
 */
public class GeneralizedRow {
    public String[] generalizedColumns = null;

    public GeneralizedRow (int size){
        generalizedColumns = new String[size];
    }
    
    @Override
    public int hashCode() {
        int hash = 3;
        hash = 67 * hash + Arrays.deepHashCode(this.generalizedColumns);
        return hash;
    }
    
    @Override
    public boolean equals(Object obj) {
        if (obj == null) {
            return false;
        }
        if (getClass() != obj.getClass()) {
            return false;
        }
        final GeneralizedRow other = (GeneralizedRow) obj;
        if (!Arrays.deepEquals(this.generalizedColumns, other.generalizedColumns)) {
            return false;
        }
        return true;
    }
    
    @Override
    public String toString() {
        return  Arrays.toString(generalizedColumns);
    }
    
}
