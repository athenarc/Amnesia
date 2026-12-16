/*
 * Copyright (C) 2015 serafeim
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
package solutions;

import data.Data;
import java.util.Arrays;


/**
 *
 * @author serafeim
 */
public class SolutionHeader implements Comparable<SolutionHeader>{
        public int[] qids;
        public int[] levels;
        Data dataset;
        
        public SolutionHeader(int[] _qids, int[] _levels, Data _dataset){
            this.qids = _qids;
            this.levels = _levels;
            this.dataset = _dataset;
        }
        
        @Override
        public int hashCode() {
            int hash = 7;
            hash = 19 * hash + Arrays.hashCode(this.qids);
            hash = 19 * hash + Arrays.hashCode(this.levels);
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
            final SolutionHeader other = (SolutionHeader) obj;
            if (!Arrays.equals(this.qids, other.qids)) {
                return false;
            }
            if (!Arrays.equals(this.levels, other.levels)) {
                return false;
            }
            return true;
        }
        
        @Override
        public String toString() {
            String stringLabel = "";
            for(int i=0; i<qids.length; i++){
                stringLabel += dataset.getColumnByPosition(qids[i]) + " ";
            }
            return stringLabel.trim();
        }
        
        public String toStringExtenteded(){
            return Arrays.toString(qids) + " " + Arrays.toString(levels);
        }
        @Override
        public int compareTo(SolutionHeader o) {
            return this.toStringExtenteded().compareTo(o.toStringExtenteded());
        }

        public String getLevelsToString(){
            String strLevel = null;
            if ( levels.length == 1){
                return ""+levels[0];
            }
            else{
                boolean FLAG = false;
                for ( int i = 0; i < levels.length ; i++){
                    if ( FLAG == false){
                        strLevel = "" + levels[i];
                        FLAG = true;
                    }
                    else{
                        strLevel = strLevel + "," +levels[i];
                    }
                }   
            }
            return strLevel;
        }
        
    }
