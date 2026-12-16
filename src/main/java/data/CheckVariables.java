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
package data;

import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.Date;

/**
 * Class for checking type of variables
 * @author jimakos
 */
public class CheckVariables {
    private static final String[] formats = { 
                "yyyy-MM-dd'T'HH:mm:ss'Z'",   "yyyy-MM-dd'T'HH:mm:ssZ",
                "yyyy-MM-dd'T'HH:mm:ss",      "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
                "yyyy-MM-dd'T'HH:mm:ss.SSSZ", "yyyy-MM-dd HH:mm:ss", 
                "MM/dd/yyyy HH:mm:ss",        "MM/dd/yyyy'T'HH:mm:ss.SSS'Z'", 
                "MM/dd/yyyy'T'HH:mm:ss.SSSZ", "MM/dd/yyyy'T'HH:mm:ss.SSS", 
                "MM/dd/yyyy'T'HH:mm:ssZ",     "MM/dd/yyyy'T'HH:mm:ss", 
                "yyyy:MM:dd HH:mm:ss",         "dd/MM/yyyy",
                "yyyy:MM:dd HH:mm:ss.SS",     "yyyy/MM/dd",
                "dd MMM yyyy",                "dd-MMM-yyy",
                "dd-MM-yyyy",                   "yyyy-MM-dd", "dd/M/yyyy", "d/M/yyyy"};   
    public String lastFormat;
                                                
                                                
    
    
    public CheckVariables(){
    }
    
    /**
     * Checks if given string is an integer
     * @param s the string to be checked
     * @return true if it can represent an integer, false otherwise
     */
    public boolean isInt(String s){
        try{ 
            int i = Integer.parseInt(s); 
            return true; 
        }
        catch(NumberFormatException er){ 
            return false; 
        }
    }
    
    
    /**
     * Checks if given string is a double
     * @param s the string to be checked
     * @return true if it can represent a double, false otherwise
     */
    public boolean isDouble(String s){
        try{ 
            String temp = s.replaceAll(",", ".");
            double d = Double.parseDouble(temp); 
            return true; 
        }
        catch(NumberFormatException er){ 
            return false; 
        }
    }
    
    public boolean isDate (String s){
        if ( s != null) {
            for (String parse : formats) {
                SimpleDateFormat sdf = new SimpleDateFormat(parse);
                try {
                    Date date = sdf.parse(s);
                    if (s.equals(sdf.format(date))){
                        this.lastFormat = parse;
                        amnesia.config.DebugOutput.println("Printing the value of requst parse " + parse);
                        return true;
                    }
                    amnesia.config.DebugOutput.println("Printing the value of " + parse);
                } catch (ParseException e) {

                }
            }
        }
        return false;
    }
       
}
