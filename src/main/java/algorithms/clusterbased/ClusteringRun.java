/*
 * To change this license header, choose License Headers in Project Properties.
 * To change this template file, choose Tools | Templates
 * and open the template in the editor.
 */
package algorithms.clusterbased;

import data.DiskData;
import hierarchy.Hierarchy;
import hierarchy.ranges.RangeDouble;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Set;
import java.util.concurrent.Semaphore;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Level;
import java.util.logging.Logger;
import data.Pair;

/**
 * One run of the clustering: what its worker threads share. (These were static fields, so two runs at
 * the same time used each other's data.) The code of the threads is unchanged.
 *
 * @author nikos
 */
public class ClusteringRun {
    private Semaphore semaphore,semaphoreSplit,semaphoreUpdate;
    private Clusters clusters;
    private Centroid[] centroids;
    private int caseRun = -1; // 0 fill clusters, 1 remove small clusters
    private ArrayList<Integer> consumerClustersIds;
    private removeValues[] producerMoves;
    private List<Integer> empty,fill;
    private Double[][] records;
    private Pair<Double[],List<Integer>>[] randomRecs;
    private AtomicInteger clusterIdCounter;
    private ClusterDistTree distTree; 
    private Map<Integer,Double[][]> clusterRecs;
    private Double[][][] anonymizedRecs;
    private Integer[] clustersIds;
    private int nextRemove;
    public void setCase(int cr){
        caseRun = cr;
        
    }

    public void setAnonymize(Map<Integer,Double[][]> rCl, Double[][][] anoRec, Integer[] clIds){
        clusterRecs = rCl;
        anonymizedRecs = anoRec;
        clustersIds = clIds;
    }

    public void setRandom(Centroid[] c, Pair<Double[],List<Integer>>[]  rRecs, Clusters cl){
        randomRecs = rRecs;
        centroids = c;
        clusters = cl;
        clusterIdCounter = new AtomicInteger(0);
    }

    public void setSplit(Clusters cl){
        clusters = cl;
        clusterIdCounter = new AtomicInteger(clusters.getLastClusterId());
    }

    public void setRecords(Double[][] r, ClusterDistTree cl){
        records = r;
        distTree = cl;
        if(r==null){
            System.gc();
            Runtime.getRuntime().gc();
        }
    }

    public void setConsumer(List<Integer> c){
        consumerClustersIds = new ArrayList<>(c);
        empty = new ArrayList<Integer>();
        fill = new ArrayList<Integer>();
        producerMoves = new removeValues[c.size()*(clusters.getK()-1)];
        nextRemove = 0;
        // Not left to the constructors: in the first analysis after the start, none that makes it may have run.
        semaphore = new Semaphore(1);
    }

    public void setCentroids(Centroid[] clCen){
        centroids = clCen;
    }

    // The first error of any worker thread: the run must stop, not continue with part of the data.
    private volatile Throwable failure;

    void clearFailure(){
        failure = null;
    }

    private void fail(Throwable t){
        if(failure == null){
            failure = t;
        }
    }

    void throwIfFailed(){
        Throwable t = failure;
        if(t instanceof OutOfMemoryError){
            throw (OutOfMemoryError) t;
        }
        if(t != null){
            throw new IllegalStateException("Clustering failed in a worker thread", t);
        }
    }

    class removeValues{
        int removeCluster;
        int newCluster;
        double distance;
        Double[] record;
        
        removeValues(int rC, Double[] r, int nC, double d){
            this.removeCluster = rC;
            this.record = r;
            this.distance = d;
            this.newCluster = nC;
        }
    }

    class Slave extends Thread{
        private int slaveId;
        private DiskData data;
        private Map<Integer,Hierarchy> quasi;
        private RangeDouble range;
        private List<Integer> bigClusters;
        
        
        private Map<Integer,Hierarchy> hierarchies;
        
        
        
        public Slave(int id,Centroid[] c, DiskData d,Clusters cl,RangeDouble r){
            this.slaveId = id;
            this.data = d;
            this.range = r;
            
            if(this.slaveId == 1){
                clusters = cl;
                centroids = c;
            }
        }
        
        public Slave(int id, RangeDouble r,Map<Integer,Hierarchy> h){
            this.slaveId = id;
            this.range = r;
            this.hierarchies = h;
            if(this.slaveId == 1){
                semaphoreSplit = new Semaphore(1);
            }
        }
        
        public Slave(int id,Map<Integer,Hierarchy> h,List<Integer> bigCl){
            this.slaveId = id;
            this.hierarchies = h;
            this.bigClusters = bigCl;
            if(this.slaveId == 1){
                semaphoreSplit = new Semaphore(1);
            }
        }
        
        public Slave(int id, Clusters cl,  Centroid[] c, DiskData d, Map<Integer,Hierarchy> q,RangeDouble r){
            this.slaveId = id;
            this.data = d;
            this.range = r;
            this.quasi = q;
            
            
            if(this.slaveId == 1){
                clusters = cl;
                centroids = c;
                caseRun = -1;
                semaphore = new Semaphore(1);
                semaphoreSplit = new Semaphore(1);
                semaphoreUpdate = new Semaphore(1);
            }
            
            
            amnesia.config.DebugOutput.println("Thread "+this.slaveId+" constructed");
        }
        
        public Slave(int id, DiskData d,Map<Integer,Hierarchy> q,RangeDouble r){
            this.slaveId = id;
            this.data = d;
            this.quasi = q;
            this.range = r;

        }
        
        public Slave(int id, DiskData d,Map<Integer,Hierarchy> q){
            this.slaveId = id;
            this.data = d;
            this.quasi = q;

        }
        
        
            
        public void setRange(RangeDouble r){
            this.range = r;
        }
            
        public RangeDouble getRange(){
            return this.range;
        }
                        
            
        
        
        public void run(){
            try{
                work();
            }catch(Throwable t){
                fail(t);
            }
        }

        private void work(){
            switch(caseRun){
                case 0:
                    findDistance();
                    break;
                case 1:
                    removeClusters();
                    break;
                case 2:
                    fillClusters();
                    break;
                case 3:
                    splitClusters();
                    break;
                case 4:
                    anonymize();
            }
        }
        
        public void anonymize(){
            amnesia.config.DebugOutput.println("Thread "+this.slaveId+" range "+range);
            for(int i=range.getLowerBound().intValue(); i <= range.getUpperBound().intValue(); i++){
                clusters.anonymizeCluster(clustersIds[i],centroids[clustersIds[i]],data,anonymizedRecs,clusterRecs.get(clustersIds[i]),i);
            }
        }
        
        public void splitClusters(){
            
            Map<Integer,Double[][]> records;
            amnesia.config.DebugOutput.println("Thrad big "+this.slaveId+" "+this.bigClusters.size());
            synchronized(clusters){
                records = clusters.getClusterDatasetRecs(this.bigClusters,false);
            }
            
            for(Integer cluster : this.bigClusters){
                Double[][] clusterRecords = records.get(cluster);
                
                Centroid newCentroid = new Centroid(cluster,this.hierarchies,clusterRecords[0],true);
                for(int i=1; i<clusters.getK(); i++){
                    double distance = newCentroid.computeDistance(clusterRecords[i],true);
                    synchronized(clusters){
                        clusters.update(cluster, clusterRecords[i][0].intValue(), distance);
                    }
                    newCentroid.update(clusterRecords[i],true);
                }
                
                centroids[cluster] = newCentroid;
                
                int remainder = clusterRecords.length % clusters.getK();
                int i=clusters.getK();
                int size_cluster=0;
                int newClusterId = clusterIdCounter.incrementAndGet();
                clusters.setSize(newClusterId, 0);
                while(remainder!=0){
                    synchronized(clusters){
                        clusters.remove(cluster, clusterRecords[i][0].intValue());
                        clusters.put(newClusterId, clusterRecords[i][0].intValue(), 0.0, semaphoreSplit);
                    }
                    size_cluster++;
                    if(size_cluster == 1){
                        newCentroid = new Centroid(newClusterId,this.hierarchies,clusterRecords[i],true);
                    }
                    else{
                        double distance = newCentroid.computeDistance(clusterRecords[i],true);
                        synchronized(clusters){
                            clusters.update(newClusterId, clusterRecords[i][0].intValue(), distance);
                        }
                        newCentroid.update(clusterRecords[i],true); 
                    }
                    remainder--;
                    i++;
                }
                
                int counter=0;
                while(i<clusterRecords.length){
                    if(counter % clusters.getK() == 0 && counter != 0){
                        centroids[newClusterId] = newCentroid;
                        newClusterId = clusterIdCounter.incrementAndGet();
                        clusters.setSize(newClusterId, 0);
                        size_cluster=0;
                        counter = 0;
                    }
                    
                    synchronized(clusters){
                        clusters.remove(cluster, clusterRecords[i][0].intValue());
                        clusters.put(newClusterId, clusterRecords[i][0].intValue(), 0.0, semaphoreSplit);
                    }
                    counter++;
                    size_cluster++;
                    
                    if(size_cluster == 1){
                        newCentroid = new Centroid(newClusterId,this.hierarchies,clusterRecords[i],true);
                    }
                    else{
                        double distance = newCentroid.computeDistance(clusterRecords[i],true);
                        synchronized(clusters){
                            clusters.update(newClusterId, clusterRecords[i][0].intValue(), distance);
                        }
                        newCentroid.update(clusterRecords[i],true); 
                    }
                    i++;
                }
                centroids[newClusterId] = newCentroid;
            }
            
        }
        
        public void fillClusters(){
            int clusterId;
            amnesia.config.DebugOutput.println("Slave "+this.slaveId+" range "+range);
            for(int i=this.range.lowerBound.intValue(); i<=this.range.upperBound.intValue(); i++){
                if(randomRecs[i]!=null){
                    List<Integer> recordsIds = randomRecs[i].getValue();
                    clusterId = clusterIdCounter.incrementAndGet();
                    for(Integer recordId : recordsIds){
                        synchronized(clusters){
                            clusters.put(clusterId,recordId,0.0,semaphoreSplit);
                        }
                    }
                    Centroid centroid = new Centroid(clusterId,this.hierarchies,randomRecs[i].getKey(),true);
                    centroids[clusterId] =  centroid;
                    clusters.setSize(clusterId,recordsIds.size());
                }
            }
        }
        
        public void findDistance(){
            amnesia.config.DebugOutput.println("Thread "+this.slaveId+"distance");
            int recordId;
            int newCluster;
            Centroid cOld=null,cNew=null;       
            try{
                int start = this.range.lowerBound.intValue();
                int end = this.range.upperBound.intValue() >= records.length ? records.length-1 : this.range.upperBound.intValue();
                
                
                amnesia.config.DebugOutput.println("Thread "+this.slaveId+" start "+start+" end "+end);
                for(int i=start; i<=end; i++){
                    
                    Double[] record = records[i];
                    if(record[0]!=null){
                        recordId = record[0].intValue();
                        double minDistance = 10000000.0;
                        int centroidCluster = -1;
                        
                        
                        if(distTree == null){
    //                        amnesia.config.DebugOutput.println("Den Mapinei sto dist Tree slave "+this.slaveId);
                            for(int j=0; j<=clusters.getLastClusterId(); j++){
                                Centroid c = centroids[j];
                                if(c!=null){
                                    double distance = c.computeDistance(record,true);
                                    if(distance < minDistance){
                                        minDistance = distance;
                                        centroidCluster = j;
                                    }    
                                }
                            }
                            
                            
                            if(centroidCluster < 0){
                                throw new IllegalStateException("No cluster found for a record");
                            }
                            // The centroid changes together with its cluster, one thread at a time.
                            synchronized(clusters){
                                newCluster = clusters.put(centroidCluster,recordId,minDistance,semaphoreSplit);
                                if(newCluster > 0){
                                    cOld = clusters.getCentroid(centroidCluster,this.quasi);
                                    cNew = clusters.getCentroid(newCluster,this.quasi);
                                    centroids[centroidCluster] = cOld;
                                    centroids[newCluster] = cNew;
                                }
                                else{
                                    centroids[centroidCluster].update(record,true);
                                }
                            }
                        }
                        else{
    //                        amnesia.config.DebugOutput.println("Mapinei sto dist Tree slave "+this.slaveId);
                            RangeDouble rangeCentroids = distTree.findRange(record);
                            for(int j=rangeCentroids.getLowerBound().intValue(); j<=rangeCentroids.getUpperBound().intValue(); j++){
                                Centroid c = centroids[j];
                                if(c!=null){
                                    double distance = c.computeDistance(record,true);
                                    if(distance < minDistance){
                                        minDistance = distance;
                                        centroidCluster = j;
                                    }    
                                }
                            }
                            
                            while(centroidCluster<0){
                                amnesia.config.DebugOutput.println("Record "+record+" not found range "+rangeCentroids+" thread "+this.slaveId);
                                rangeCentroids = new RangeDouble(rangeCentroids.getUpperBound()+1,rangeCentroids.getUpperBound()+distTree.getChildren());
                                for(int j=rangeCentroids.getLowerBound().intValue(); j<=rangeCentroids.getUpperBound().intValue(); j++){
                                    Centroid c = centroids[j];
                                    if(c!=null){
                                        double distance = c.computeDistance(record,true);
                                        if(distance < minDistance){
                                            minDistance = distance;
                                            centroidCluster = j;
                                        }    
                                    }
                                }
                                
                            }
                            
                            if(centroidCluster>=0){
                                synchronized(clusters){
                                    newCluster = clusters.put(centroidCluster,recordId,minDistance,null);
                                    centroids[centroidCluster].update(record,true); 
                                }
                            }
                            else{
                                amnesia.config.DebugOutput.println("Record "+record+" not found range "+rangeCentroids+" thread "+this.slaveId);
                            }
                        }
                        
                    }
    //                else{
    //                    break;
    //                }
                }
                amnesia.config.DebugOutput.println("End find distance thread "+this.slaveId);
            }catch(Exception e){
                amnesia.config.DebugOutput.exception(e);
                fail(e);
                amnesia.config.DebugOutput.errPrintln("Error slave "+this.slaveId+" find distance "+e.getMessage());
            }
        }
        
        public void removeClusters(){
            amnesia.config.DebugOutput.println("Thread id "+this.slaveId+" "+"remove clusters");
            int clusterId = -1;
            
            
            try {
                synchronized(consumerClustersIds){
                    while(!consumerClustersIds.isEmpty()){
                        clusterId = consumerClustersIds.get(0);
                        consumerClustersIds.remove(0);
                        if(!fill.contains(clusterId)){
                            empty.add(clusterId);
                            Double[][] clusterRecords;
                            synchronized(clusters){
                                clusterRecords = clusters.getRecords(clusterId,false);
                            }
                            for(int i=0; i<clusterRecords.length; i++){
                                double minDistance = 10000000.0;
                                int centroidCluster = -1;
                                for(int j=0; j<=clusters.getLastClusterId(); j++){
                                    Centroid c = centroids[j];

                                    if(c!=null && j != clusterId &&  !empty.contains(j)){
                                        double distance = c.computeDistance(clusterRecords[i],true);
                                        if(distance < minDistance){
                                            minDistance = distance;
                                            centroidCluster = j;
                                        }    
                                    }
                                }
                                semaphore.acquire();
                                producerMoves[nextRemove++] = new removeValues(clusterId,clusterRecords[i],centroidCluster,minDistance);
                                semaphore.release();
                                fill.add(centroidCluster);
                            }
                        }
                    }
                }
                int splitCluster,removeSize=0;
                Centroid cOld = null, cNew = null;
                while(true && this.slaveId == 1){
                    removeValues rValues = producerMoves[removeSize];
                    Double[] record = rValues.record;
                    clusters.remove(rValues.removeCluster, record[0].intValue());
                    splitCluster = clusters.put(rValues.newCluster, record[0].intValue(), rValues.distance,null);
                    if(splitCluster > 0){
                        cOld = clusters.getCentroid(rValues.newCluster,this.quasi);
                        cNew = clusters.getCentroid(splitCluster,this.quasi);
                    }
                    if(splitCluster < 0){
                        centroids[rValues.newCluster].update(record,true);
                    }
                    else{
                        centroids[rValues.newCluster] = cOld;
                        centroids[splitCluster] = cNew;
                    }

                    if(removeSize==nextRemove-1){
                        break;
                    }
                    else{
                        removeSize++;
                    }
                }
                if(this.slaveId == 1){
                    clusters.executeBatch();
                }
                amnesia.config.DebugOutput.println("Thread "+this.slaveId+" Done!");
                
            } catch (Exception ex) {
                amnesia.config.DebugOutput.exception(ex);
                fail(ex);
                amnesia.config.DebugOutput.errPrintln("Error slave small clusters "+ex.getMessage()+" clusterId "+clusterId);
                amnesia.config.DebugOutput.exception(ex);
            }
            
        }
        }
}
