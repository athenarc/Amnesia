/*
 * To change this license header, choose License Headers in Project Properties.
 * To change this template file, choose Tools | Templates
 * and open the template in the editor.
 */
package algorithms.clusterbased;

import algorithms.Algorithm;
import algorithms.flash.GridNode;
import algorithms.mixedkmanonymity.MixedApriori;
import data.Data;
import data.DiskData;
import graph.Graph;
import hierarchy.Hierarchy;
import hierarchy.ranges.RangeDouble;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Set;
import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.Semaphore;
import java.util.logging.Level;
import java.util.logging.Logger;
import data.Pair;

/**
 *
 * @author nikos
 */
public class ClusterBasedAlgorithm implements Algorithm {

    DiskData diskData;
    Map<Integer, Hierarchy> hierarchies = null;
    Integer k;
    Integer clusters;
    Pair<Double[], List<Integer>>[] randomRecords;
    int sizeRandomCluster;
    Double[] recordCentroid;
    Clusters diskClusters;
    Centroid[] clustersCentroids;
    private final ClusteringRun run = new ClusteringRun();
    ClusteringRun.Slave[] slaves;
    int numOfSlaves = 4;
    int treeChildClusters = 5;
    int numRecordsMain;
    Map<Integer, RangeDouble> rangeThreads;
    final int partOfData = 8;
    int numRecsSlave;
    ClusterDistTree cltree = null;
    int initialClusters;
    double clustersProportion = 0.0005;

    public ClusterBasedAlgorithm(Data data) {
        this.diskData = (DiskData) data;
    }

    public ClusterBasedAlgorithm() {

    }

    @Override
    public void setDataset(Data dataset) {
        this.diskData = (DiskData) dataset;
    }

    @Override
    public void setHierarchies(Map<Integer, Hierarchy> hierarchies) {
        this.hierarchies = hierarchies;
    }

    @Override
    public void setArguments(Map<String, Integer> arguments) {
        this.k = arguments.get("k");
        this.clusters = this.diskData.getRecordsTotal() / k;
        amnesia.config.DebugOutput.println("Clusters " + this.clusters);
    }

    private void clear() {
        this.diskClusters.daleteClusterTable();
        this.diskData.deleteCheckedTable();
    }

    /** Records left out of the result: too few outliers to form a group of k. */
    private int suppressed = 0;

    public int getSuppressed() {
        return this.suppressed;
    }

    @Override
    public void anonymize() {
        run.clearFailure();
        boolean done = false;
        try {
            runClustering();
            run.throwIfFailed();
            // Every record must be accounted for and every group must have at least k records,
            // otherwise there is no result at all.
            this.diskData.verifyAnonymized(this.k, this.hierarchies.keySet(), this.suppressed);
            done = true;
        } finally {
            if (!done) {
                this.diskData.abandonAnonymized();
            }
        }
    }

    private void runClustering() {
        long end;
        long start2;
        long start = System.currentTimeMillis();
//        for (Entry<Integer, Hierarchy> entryHier : this.hierarchies.entrySet()) {
//            Hierarchy hier = entryHier.getValue();
//            if (hier.getHierarchyType().equals("range")) {
//                hier.setDictionaryData(this.diskData.getDictionary());
//            }
//        }
        if (initialiseClusters()) {
            run.throwIfFailed();
            initialiseSlaves();
            fillClusters();
            run.throwIfFailed();
            end = System.currentTimeMillis();

            amnesia.config.DebugOutput.println("Initialisation and filling Time is " + (end - start) + " ms");
            amnesia.config.DebugOutput.println("Initialisation and filling Time is " + (end - start) / 1000.0 + " s");
            amnesia.config.DebugOutput.println("Initialisation and filling Time is " + (end - start) / 60000.0 + " min");
            start2 = System.currentTimeMillis();
            removeSmallclusters();
            run.throwIfFailed();
            end = System.currentTimeMillis();
            amnesia.config.DebugOutput.println("Removing Time is " + (end - start2) + " ms");
            amnesia.config.DebugOutput.println("Removing Time is " + (end - start2) / 1000.0 + " s");
            amnesia.config.DebugOutput.println("Removing Time is " + (end - start2) / 60000.0 + " min");

            start2 = System.currentTimeMillis();
            anonymization();
            end = System.currentTimeMillis();
            amnesia.config.DebugOutput.println("Anonymization Time is " + (end - start2) + " ms");
            amnesia.config.DebugOutput.println("Anonymization Time is " + (end - start2) / 1000.0 + " s");
            amnesia.config.DebugOutput.println("Anonymization Time is " + (end - start2) / 60000.0 + " min");

        } else {
            anonymizeSmallRecords();
            amnesia.config.DebugOutput.println("Exception ");
        }
        start2 = System.currentTimeMillis();
        clear();
        end = System.currentTimeMillis();
        amnesia.config.DebugOutput.println("Clear Time is " + (end - start2) + " ms");
        amnesia.config.DebugOutput.println("Clear Time is " + (end - start2) / 1000.0 + " s");
        amnesia.config.DebugOutput.println("Clear Time is " + (end - start2) / 60000.0 + " min");
        amnesia.config.DebugOutput.println("Time is " + (end - start) + " ms");
        amnesia.config.DebugOutput.println("Time is " + (end - start) / 1000.0 + " s");
        amnesia.config.DebugOutput.println("Time is " + (end - start) / 60000.0 + " min");
    }

    private void anonymizeSmallRecords() {
        List<Pair<Double[], List<Integer>>> smallClusters = this.diskData.getSmallRecordsClusters(k, this.hierarchies.keySet(), true);
        if (!smallClusters.isEmpty()) {
            this.diskClusters.createCluster();
            this.numOfSlaves = Math.max(1, new ForkJoinPool().getParallelism() - 1);
            Pair<Double[], List<Integer>>[] smallClustersArr = new Pair[smallClusters.size()];

            if (smallClusters.size() < numOfSlaves) {
                this.numOfSlaves = smallClusters.size();
            }

            int numSmallRecSl = (smallClusters.size() + numOfSlaves - 1) / numOfSlaves;
            RangeDouble range = new RangeDouble(0.0, (double) numSmallRecSl - 1);
            run.setCase(2);
            smallClusters.toArray(smallClustersArr);
            // There can be more of them than the clusters that were planned.
            this.clustersCentroids = new Centroid[Math.max(this.clustersCentroids.length, 2 * smallClusters.size() + 1)];
            run.setRandom(clustersCentroids, smallClustersArr, this.diskClusters);

            slaves = new ClusteringRun.Slave[this.numOfSlaves];
            for (int i = 0; i < this.numOfSlaves; i++) {
                slaves[i] = run.new Slave(i + 1, range, this.hierarchies);
                range = new RangeDouble(range.upperBound + 1, range.upperBound + numSmallRecSl >= smallClusters.size() ? smallClusters.size() - 1 : range.upperBound + numSmallRecSl);
            }

            for (int i = 0; i < this.numOfSlaves; i++) {
                slaves[i].start();
            }

            for (int i = 0; i < this.numOfSlaves; i++) {
                try {
                    slaves[i].join();
                } catch (InterruptedException ex) {
                    amnesia.config.DebugOutput.exception(ex);
                }
            }
            this.diskClusters.executeBatch();
            this.diskClusters.setLastClusterId(this.diskClusters.getmaxIdCluster());
            Double[][] records = this.diskData.getSpecificDataset(0, this.diskData.getRecordsTotal(), false);
            this.initialClusters = smallClusters.size();
            this.numOfSlaves = Math.max(1, new ForkJoinPool().getParallelism() - 1);
            slaves = new ClusteringRun.Slave[numOfSlaves];
            if (this.diskData.getRows() != 0) {

                if (this.diskData.getRows() < this.numOfSlaves) {
                    this.numOfSlaves = this.diskData.getRows();
                    slaves = new ClusteringRun.Slave[numOfSlaves];
                }

                int newNumRec = (this.diskData.getRows() + numOfSlaves - 1) / numOfSlaves;
                RangeDouble nRange = new RangeDouble(0.0, (double) newNumRec - 1);
                run.setRecords(records, null);
                for (int i = 0; i < this.numOfSlaves; i++) {
                    slaves[i] = run.new Slave(i + 1, this.diskClusters, this.clustersCentroids, this.diskData, this.hierarchies, nRange);
                    if (i == 0) {
                        run.setCase(0);
                    }
                    slaves[i].start();
                    nRange = new RangeDouble(nRange.upperBound + 1, nRange.upperBound + newNumRec >= this.diskData.getRows() ? this.diskData.getRows() - 1 : nRange.upperBound + newNumRec);
                }

                for (int i = 0; i < this.numOfSlaves; i++) {
                    try {
                        slaves[i].join();
                    } catch (InterruptedException ex) {
                        amnesia.config.DebugOutput.exception(ex);
                    }
                }

                this.diskClusters.executeBatch();
            }

            run.throwIfFailed();
            removeSmallclusters();
            run.throwIfFailed();
            anonymization();
        } else {
            this.diskData.cloneOriginalToAnonymize();
        }
    }

    private boolean initialiseClusters() {
        Pair<Pair<Double[], List<Integer>>[], Integer> returnedRandom;
        this.diskData.createAnonymizedTable();
        this.diskData.createChekedTable();
        returnedRandom = this.diskData.getRandomRecords(this.clusters, this.hierarchies.keySet());
        this.randomRecords = returnedRandom.getKey();
        this.sizeRandomCluster = returnedRandom.getValue();
        this.clustersCentroids = new Centroid[2 * this.clusters + 1];

        amnesia.config.DebugOutput.println("Clusters real " + this.sizeRandomCluster);
        this.diskClusters = new Clusters(this.diskData.getUrlDataBase(), this.clusters, k);

        int counterCluster = 0;
        int sumAnonymized = 0;
        int clusterSmallest = 0;
        for (int i = 0; i < this.sizeRandomCluster; i++) {

            List<Integer> similarRecords = randomRecords[i].getValue();
            if (similarRecords.size() >= this.k) {
                diskData.fillAnonymizedRecords(similarRecords);
                randomRecords[i] = null;
                sumAnonymized++;
            }
        }

        this.diskClusters.createCluster();

        this.numOfSlaves = Math.max(1, new ForkJoinPool().getParallelism() - 1);
        int numRandomRecSl = (sizeRandomCluster + numOfSlaves - 1) / numOfSlaves;
        RangeDouble range = new RangeDouble(0.0, (double) numRandomRecSl - 1);
        run.setCase(2);
        run.setRandom(clustersCentroids, randomRecords, this.diskClusters);
        slaves = new ClusteringRun.Slave[this.numOfSlaves];
        for (int i = 0; i < this.numOfSlaves; i++) {
            slaves[i] = run.new Slave(i + 1, range, this.hierarchies);
            range = new RangeDouble(range.upperBound + 1, range.upperBound + numRandomRecSl >= sizeRandomCluster ? sizeRandomCluster - 1 : range.upperBound + numRandomRecSl);
        }

        for (int i = 0; i < this.numOfSlaves; i++) {
            slaves[i].start();
        }

        for (int i = 0; i < this.numOfSlaves; i++) {
            try {
                slaves[i].join();
            } catch (InterruptedException ex) {
                amnesia.config.DebugOutput.exception(ex);
            }
        }

        this.diskData.executeAnonymizedBatch();
        this.diskClusters.executeBatch();
        amnesia.config.DebugOutput.println("Last " + (this.sizeRandomCluster - sumAnonymized) + " Max " + this.diskClusters.getmaxIdCluster() + " sum recs " + counterCluster + " very small records " + clusterSmallest);
        this.diskClusters.setLastClusterId(this.diskClusters.getmaxIdCluster());
        this.initialClusters = this.diskClusters.getLastClusterId();
        if (very_small_k()) {
            int i = 0;

            while (this.randomRecords[i] == null) {
                i++;
            }
            Double[] simple_rec = this.randomRecords[i].getKey();
            this.randomRecords = null;
            this.diskClusters.setSplit(!very_small_k());
            int childsTree;
            if (((int) (this.diskClusters.getLastClusterId() * this.clustersProportion)) > 1) {
                amnesia.config.DebugOutput.println("Edw mpainei cluster Tree");
                childsTree = ((int) (this.diskClusters.getLastClusterId() * this.clustersProportion));
            } else {
                childsTree = 30;
            }
            this.cltree = new ClusterDistTree(this.clustersCentroids, childsTree, this.diskClusters.getmaxIdCluster());
            amnesia.config.DebugOutput.println("Tree dist build");
            cltree.print();
            RangeDouble simpleRange = cltree.findRange(simple_rec);
            amnesia.config.DebugOutput.println("Range search " + simpleRange);
        }
        return this.diskClusters.numOfClusters() == 0 ? false : true;
    }

    private boolean very_small_k() {
//        amnesia.config.DebugOutput.println("Very small "+(this.initialClusters * 0.01));
        return ((double) this.k / this.diskData.getRecordsTotal()) < 0.001 && (this.initialClusters * 0.01) > 1 /*&& ((int)(this.initialClusters * this.clustersProportion)) > 1*/;
//        return false;
    }

    private void initialiseSlaves() {

        this.rangeThreads = new HashMap();
        amnesia.config.DebugOutput.println("Threads : " + this.numOfSlaves);
//        numRecordsMain = (this.diskData.getRecordsTotal() + numOfSlaves -1)/numOfSlaves;
        numRecordsMain = this.diskData.getRecordsTotal();
        int numRecords = (numRecordsMain + numOfSlaves - 1) / numOfSlaves;
        amnesia.config.DebugOutput.println("Main " + numRecordsMain + " slaves " + numRecords);
        RangeDouble range = new RangeDouble(0.0, (double) numRecords - 1);
        for (int i = 0; i < this.numOfSlaves; i++) {
            amnesia.config.DebugOutput.println("Thread " + (i + 1) + " range " + range.toString());
            slaves[i] = run.new Slave(i + 1, this.diskClusters, this.clustersCentroids, this.diskData, this.hierarchies, range);
            this.rangeThreads.put(i, range);
            range = new RangeDouble(range.upperBound + 1, range.upperBound + numRecords >= numRecordsMain ? numRecordsMain - 1 : range.upperBound + numRecords);
        }

    }

    private void recomputeSizeRanges(long heapRemainsSize) {
        this.numRecordsMain = ((Long) (heapRemainsSize / (this.diskData.getDataColumns() * Double.BYTES))).intValue();
        this.numRecordsMain = ((Double) (this.numRecordsMain - (this.numRecordsMain * 0.5))).intValue();
        int numRecords = (numRecordsMain + numOfSlaves - 1) / numOfSlaves;
        amnesia.config.DebugOutput.println("New Main " + numRecordsMain + " slaves " + numRecords);
        RangeDouble range = new RangeDouble(0.0, (double) numRecords - 1);
        for (int i = 0; i < this.numOfSlaves; i++) {
            amnesia.config.DebugOutput.println("Thread " + (i + 1) + " new range " + range.toString());
            slaves[i] = run.new Slave(i + 1, this.diskClusters, this.clustersCentroids, this.diskData, this.hierarchies, range);
            this.rangeThreads.put(i, range);
            range = new RangeDouble(range.upperBound + 1, range.upperBound + numRecords >= numRecordsMain ? numRecordsMain - 1 : range.upperBound + numRecords);
        }
    }

    private void fillClusters() {
        run.setCase(0);
        RangeDouble rangeMain;
        long heapFreeSize = Runtime.getRuntime().maxMemory() - (Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory());
        long recordsSize = this.numRecordsMain * this.diskData.getDataColumns() * Double.BYTES;
        amnesia.config.DebugOutput.println("Heap " + heapFreeSize + " Records " + recordsSize);
        if (recordsSize > heapFreeSize) {
            this.recomputeSizeRanges(heapFreeSize);
        }

        rangeMain = new RangeDouble(0.0, (double) this.numRecordsMain);

        Double[][] records = this.diskData.getSpecificDataset(rangeMain.lowerBound.intValue(), rangeMain.upperBound.intValue(), false);
        run.setRecords(records, this.cltree);
        amnesia.config.DebugOutput.println("Reputaton range " + rangeMain);
        while (rangeMain.upperBound <= this.diskData.getRecordsTotal()) {

            RangeDouble nRange = null;
            if (this.diskData.getRows() < this.numRecordsMain) {
                int newNumRec = (this.diskData.getRows() + numOfSlaves - 1) / numOfSlaves;
                nRange = new RangeDouble(0.0, (double) newNumRec - 1);
                for (int i = 0; i < this.numOfSlaves; i++) {
                    slaves[i].setRange(nRange);
                    nRange = new RangeDouble(nRange.upperBound + 1, nRange.upperBound + newNumRec >= this.diskData.getRows() ? this.diskData.getRows() - 1 : nRange.upperBound + newNumRec);
                }
            }

            for (int i = 0; i < this.numOfSlaves; i++) {
                slaves[i].start();
            }

            for (int i = 0; i < this.numOfSlaves; i++) {
                try {
                    slaves[i].join();
                } catch (InterruptedException ex) {
                    amnesia.config.DebugOutput.exception(ex);
                }
            }

            amnesia.config.DebugOutput.println("Ends fill");

            records = null;
            run.setRecords(null, null);
            System.gc();
            Runtime.getRuntime().gc();

            if (very_small_k()) {
                this.diskClusters.executeBatch();
                amnesia.config.DebugOutput.println("Start split");
                int numSlavesBig = this.numOfSlaves;
                List<Integer> bigClusters = this.diskClusters.getBigclusters();
                if (numSlavesBig > bigClusters.size()) {
                    numSlavesBig = bigClusters.size();
                }

                if (numSlavesBig > 1) {
                    int numClusters = (bigClusters.size() + numSlavesBig - 1) / numSlavesBig;

                    RangeDouble rangeBigCl = new RangeDouble(0.0, (double) numClusters);
                    run.setCase(3);
                    run.setSplit(this.diskClusters);
                    run.setCentroids(this.clustersCentroids);
                    for (int i = 0; i < numSlavesBig; i++) {
                        amnesia.config.DebugOutput.println("Sublist range" + rangeBigCl);
                        slaves[i] = run.new Slave(i + 1, this.hierarchies, bigClusters.subList(rangeBigCl.lowerBound.intValue(), rangeBigCl.upperBound.intValue()));
                        rangeBigCl = new RangeDouble((double) rangeBigCl.lowerBound.intValue() + numClusters, (double) rangeBigCl.upperBound.intValue() + numClusters);
                        slaves[i].start();
                        if (rangeBigCl.getUpperBound().intValue() > bigClusters.size()) {
                            rangeBigCl.setUpperBound((double) bigClusters.size());
                        }

                        if (rangeBigCl.getUpperBound().intValue() < rangeBigCl.getLowerBound()) {
                            break;
                        }
                    }

                    for (int i = 0; i < numSlavesBig; i++) {
                        try {
                            slaves[i].join();
                        } catch (InterruptedException ex) {
                            amnesia.config.DebugOutput.exception(ex);
                        }
                    }
                    this.diskClusters.executeBatch();
                    this.diskClusters.executeUpdateBatch();
                    this.diskClusters.setLastClusterId(this.diskClusters.getmaxIdCluster());
                    amnesia.config.DebugOutput.println("End split");
                }

                int childsTree;
                if (((int) (this.diskClusters.getLastClusterId() * this.clustersProportion)) > 1) {
                    childsTree = ((int) (this.diskClusters.getLastClusterId() * this.clustersProportion));
                } else {
                    childsTree = 30;
                }
                this.cltree = new ClusterDistTree(this.clustersCentroids, childsTree, this.diskClusters.getmaxIdCluster());
            }

            if (rangeMain.upperBound >= this.diskData.getRecordsTotal()) {
                break;
            }

            heapFreeSize = Runtime.getRuntime().maxMemory() - (Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory());
            recordsSize = this.numRecordsMain * this.diskData.getDataColumns() * Double.BYTES;
            amnesia.config.DebugOutput.println("2 Heap " + heapFreeSize + " Records " + recordsSize);
            if (recordsSize > heapFreeSize) {
                this.recomputeSizeRanges(heapFreeSize);
            }

            for (int i = 0; i < this.numOfSlaves; i++) {

                if (rangeMain.upperBound != this.diskData.getRecordsTotal() && i == 0) {
                    rangeMain = new RangeDouble(rangeMain.upperBound, rangeMain.upperBound + this.numRecordsMain > this.diskData.getRecordsTotal() ? (double) this.diskData.getRecordsTotal() : rangeMain.upperBound + this.numRecordsMain);
                    records = this.diskData.getSpecificDataset(rangeMain.lowerBound.intValue(), rangeMain.upperBound.intValue(), false);
                    run.setRecords(records, this.cltree);
                    run.setCase(0);
                    amnesia.config.DebugOutput.println("Reputaton range " + rangeMain);
                }
                slaves[i] = run.new Slave(i + 1, this.diskData, this.hierarchies, this.rangeThreads.get(i));
            }

        }
        run.setRecords(null, null);
        this.diskClusters.executeBatch();
        amnesia.config.DebugOutput.println("Total Size " + this.diskClusters.totalSize());
    }

    private void removeSmallclusters() {
        List<Integer> smallClustersId = this.diskClusters.getSmallClusters();
        amnesia.config.DebugOutput.println("Max ID " + this.diskClusters.getmaxIdCluster());
        if (very_small_k()) {
            if (!smallClustersId.isEmpty()) {

                Double[][] smallClusterRecords = this.diskClusters.removeSmallClusters(this.clustersCentroids, smallClustersId);

                amnesia.config.DebugOutput.println("Start tree");
                amnesia.config.DebugOutput.println("Cluster info " + this.diskClusters.numOfClusters() + " " + this.diskClusters.getmaxIdCluster());
//                int childsTree;
//                if(((int)(this.diskClusters.getmaxIdCluster() * this.clustersProportion)) == 1){
//                    childsTree = ((int)(this.diskClusters.getLastClusterId() * this.clustersProportion));
//                }
//                else{
//                   childsTree = 30; 
//                }
                if (this.diskClusters.numOfClusters() > 10000) {
                    this.cltree = new ClusterDistTree(this.clustersCentroids, ((int) (this.diskClusters.getmaxIdCluster() * this.clustersProportion)), this.diskClusters.getmaxIdCluster());
                    this.cltree.print();
                } else {
                    this.cltree = null;
                }
                amnesia.config.DebugOutput.println("End tree");
                amnesia.config.DebugOutput.println("Unique " + smallClusterRecords.length);
                int numRecordsSlave = (smallClusterRecords.length + numOfSlaves - 1) / numOfSlaves;
                amnesia.config.DebugOutput.println("Unique " + smallClusterRecords.length + " Rec per slave " + numRecordsSlave);
                RangeDouble rangeRec = new RangeDouble(0.0, (double) numRecordsSlave - 1);

                for (int i = 0; i < this.numOfSlaves; i++) {
                    slaves[i] = run.new Slave(i + 1, this.diskClusters, this.clustersCentroids, this.diskData, this.hierarchies, rangeRec);
                    if (i == 0) {
                        run.setCase(0);
                        run.setRecords(smallClusterRecords, this.cltree);
                    }
                    slaves[i].start();
                    rangeRec = new RangeDouble(rangeRec.upperBound + 1, rangeRec.upperBound + numRecordsSlave >= smallClusterRecords.length ? smallClusterRecords.length - 1 : rangeRec.upperBound + numRecordsSlave);
                }

                for (int i = 0; i < this.numOfSlaves; i++) {
                    try {
                        slaves[i].join();
                    } catch (InterruptedException ex) {
                        amnesia.config.DebugOutput.exception(ex);
                    }
                }
                this.diskClusters.executeBatch();
                amnesia.config.DebugOutput.println("Total Size remove unique " + this.diskClusters.totalSize());

                amnesia.config.DebugOutput.println("Start split");
                int slaveBig = this.numOfSlaves;
                List<Integer> bigClusters = this.diskClusters.getBigclusters();
                if (slaveBig > bigClusters.size()) {
                    slaveBig = bigClusters.size();
                }
                if (slaveBig > 0) {
                    int numClusters = (bigClusters.size() + slaveBig - 1) / slaveBig;
                    RangeDouble rangeBigCl = new RangeDouble(0.0, (double) numClusters);
                    run.setCase(3);
                    run.setSplit(this.diskClusters);
                    run.setCentroids(this.clustersCentroids);
                    for (int i = 0; i < slaveBig; i++) {
                        amnesia.config.DebugOutput.println("Sublist range" + rangeBigCl);
                        if (rangeBigCl.getLowerBound() > rangeBigCl.getUpperBound()) {
                            break;
                        }
                        slaves[i] = run.new Slave(i + 1, this.hierarchies, bigClusters.subList(rangeBigCl.lowerBound.intValue(), rangeBigCl.upperBound.intValue()));
                        rangeBigCl = new RangeDouble((double) rangeBigCl.lowerBound.intValue() + numClusters, (double) rangeBigCl.upperBound.intValue() + numClusters);
                        slaves[i].start();
                        if (rangeBigCl.getUpperBound().intValue() > bigClusters.size()) {
                            rangeBigCl.setUpperBound((double) bigClusters.size());
                        }
                    }

                    for (int i = 0; i < slaveBig; i++) {
                        try {
                            slaves[i].join();
                        } catch (InterruptedException ex) {
                            amnesia.config.DebugOutput.exception(ex);
                        }
                    }
                    this.diskClusters.executeBatch();
                    this.diskClusters.executeUpdateBatch();
                    this.diskClusters.setLastClusterId(this.diskClusters.getmaxIdCluster());
                    amnesia.config.DebugOutput.println("End split");
                    amnesia.config.DebugOutput.println("Total Size after split big " + this.diskClusters.totalSize());
                }

                amnesia.config.DebugOutput.println("Total Size " + this.diskClusters.totalSize());
                smallClustersId = this.diskClusters.getSmallClusters();
            }
        } else {

            run.setCase(1);
            run.setCentroids(clustersCentroids);
            this.numOfSlaves = Math.max(1, new ForkJoinPool().getParallelism() - 1);
            this.slaves = new ClusteringRun.Slave[numOfSlaves];
            boolean exit = false;
            while (!smallClustersId.isEmpty()) {
                switch (smallClustersId.size()) {
                    case 1:
                        amnesia.config.DebugOutput.println("Case 1 " + smallClustersId.get(0));
                        shiftToClosest(smallClustersId.get(0));
                        exit = true;
                        break;
                    default:
                        amnesia.config.DebugOutput.println("Switch case " + smallClustersId.size());
                        run.setCentroids(clustersCentroids);
                        run.setConsumer(smallClustersId);
                        if (smallClustersId.size() < this.numOfSlaves) {
                            this.numOfSlaves = smallClustersId.size();
                            slaves = new ClusteringRun.Slave[this.numOfSlaves];
                        }

                        for (int i = 0; i < slaves.length; i++) {
                            slaves[i] = run.new Slave(i + 1, this.diskData, this.hierarchies);
                            slaves[i].start();
                        }

                        for (int i = 0; i < slaves.length; i++) {
                            try {
                                slaves[i].join();
                            } catch (InterruptedException ex) {
                                amnesia.config.DebugOutput.exception(ex);
                                amnesia.config.DebugOutput.exception(ex);
                            }
                        }

                        run.throwIfFailed();
                        this.diskClusters.executeBatch();
                        List<Integer> emptyClusters = this.diskClusters.removeEmptyClusters();
                        if (!emptyClusters.isEmpty()) {
                            for (Integer cluster : emptyClusters) {
                                this.clustersCentroids[cluster] = null;
                            }
                        }
                        break;

                }
                if (exit) {
                    break;
                }
                int before = smallClustersId.size();
                smallClustersId = this.diskClusters.getSmallClusters();
                if (smallClustersId.size() >= before) { // would never end
                    throw new IllegalStateException("The small clusters cannot be merged");
                }
            }
        }
        amnesia.config.DebugOutput.println("Total size " + this.diskClusters.totalSize());
        amnesia.config.DebugOutput.println("Done!");
    }

    private void shiftToClosest(int clusterId) {
        int newCluster;
        Centroid cOld = null, cNew = null;
        boolean otherCluster = false;
        for (int j = 0; j <= this.diskClusters.getLastClusterId(); j++) {
            otherCluster |= j != clusterId && this.clustersCentroids[j] != null;
        }
        if (!otherCluster) {
            // Too few outliers: fewer than k records, and no other cluster to put them in.
            this.suppressed = this.diskClusters.getSize(clusterId);
            this.clustersCentroids[clusterId] = null;
            this.diskClusters.removeSize(clusterId);
        } else {
            this.clustersCentroids[clusterId] = null;
            Double[][] records = this.diskClusters.getRecords(clusterId, false);
            for (int i = 0; i < records.length; i++) {
                double minDistance = 100000000.0;
                int centroidCluster = -1;

                for (int j = 0; j <= this.diskClusters.getLastClusterId(); j++) {
                    Centroid c = this.clustersCentroids[j];
                    if (c != null) {
                        double distance = c.computeDistance(records[i], true);
                        if (distance < minDistance) {
                            minDistance = distance;
                            centroidCluster = j;
                        }
                    }

                }

                this.diskClusters.remove(clusterId, records[i][0].intValue());
                newCluster = this.diskClusters.put(centroidCluster, records[i][0].intValue(), minDistance, null);
                if (newCluster > 0) {
                    cOld = this.diskClusters.getCentroid(centroidCluster, this.hierarchies);
                    cNew = this.diskClusters.getCentroid(newCluster, this.hierarchies);
                }

                if (newCluster < 0) {
                    this.clustersCentroids[centroidCluster].update(records[i], true);
                } else {
                    this.clustersCentroids[centroidCluster] = cOld;
                    this.clustersCentroids[newCluster] = cNew;
                }

            }
            this.diskClusters.executeBatch();
            this.diskClusters.removeSize(clusterId);
        }
    }

    private void anonymization() {
        this.treeChildClusters = (int) (this.diskClusters.numOfClusters() * 0.25);
        long recordSize = this.treeChildClusters * 2 * (this.k - 1) * Double.BYTES;    //// records from clusters which will come in the main memory 
        long heapFreeSize = Runtime.getRuntime().maxMemory() - (Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory());
        if (recordSize > heapFreeSize) {
            long availableSize = ((Long) (heapFreeSize * 10 / 100));
            this.treeChildClusters = ((Long) (availableSize / (2 * (this.k - 1) * Double.BYTES))).intValue();
        }
        if (this.treeChildClusters == 0) {
            this.diskData.createAnonymizedQuery();
            this.diskData.initialiseStatement();
            amnesia.config.DebugOutput.println("Very small num of clusters");
            Integer[] clusterIds = this.diskClusters.getClustersIds();
            Map<Integer, Double[][]> recordsClusters = this.diskClusters.getClusterDatasetRecs(Arrays.asList(clusterIds), false);
            Double[][][] clusterRecords = new Double[clusterIds.length][][];
            int i = 0;
            for (Integer clusterId : clusterIds) {
                diskClusters.anonymizeCluster(clusterId, clustersCentroids[clusterId], diskData, clusterRecords, recordsClusters.get(clusterId), i++);
            }
            this.diskData.executeAnonymizedClusterBatch(clusterRecords);
            this.diskData.closeConnection();

        } else {
            ClusterTree tree = new ClusterTree(this.clustersCentroids, this.treeChildClusters, this.diskClusters);
            this.diskData.createAnonymizedQuery();
            this.diskData.initialiseStatement();
            this.diskData.copyDB();
            this.diskClusters.setTempDb(this.diskData.getUrlTempDb());
            Integer[] clusters;
            int totalClusters = 0;

            while ((clusters = tree.getNextClusters()) != null) {
                totalClusters += clusters.length;
                amnesia.config.DebugOutput.println("Clusters " + clusters.length + " total " + totalClusters);

                Double[][][] clusterRecords = new Double[clusters.length][][];
                Map<Integer, Double[][]> recordsClusters = this.diskClusters.getClusterDatasetRecs(Arrays.asList(clusters), true);
                if (clusters.length > numOfSlaves) {
                    int numClusters = (clusters.length + numOfSlaves - 1) / numOfSlaves;
                    RangeDouble rangeSlaveClusters = new RangeDouble(0.0, (double) numClusters - 1);
                    run.setCase(4);
                    run.setAnonymize(recordsClusters, clusterRecords, clusters);
                    for (int i = 0; i < this.numOfSlaves; i++) {
                        slaves[i] = run.new Slave(i + 1, clustersCentroids, diskData, diskClusters, rangeSlaveClusters);
                        slaves[i].start();
                        rangeSlaveClusters = new RangeDouble(rangeSlaveClusters.getUpperBound() + 1, rangeSlaveClusters.getUpperBound() + numClusters > clusters.length - 1 ? clusters.length - 1 : rangeSlaveClusters.getUpperBound() + numClusters);
                    }

                    for (int i = 0; i < slaves.length; i++) {
                        try {
                            slaves[i].join();
                        } catch (InterruptedException ex) {
                            amnesia.config.DebugOutput.exception(ex);
                            amnesia.config.DebugOutput.exception(ex);
                        }
                    }
                    this.diskData.executeAnonymizedClusterBatch(clusterRecords);
                } else {
                    RangeDouble rangeSlaveClusters = new RangeDouble(0.0, 0.0);
                    run.setCase(4);
                    run.setAnonymize(recordsClusters, clusterRecords, clusters);
                    for (int i = 0; i < clusters.length; i++) {
                        slaves[i] = run.new Slave(i + 1, clustersCentroids, diskData, diskClusters, rangeSlaveClusters);
                        slaves[i].start();
                        rangeSlaveClusters = new RangeDouble(rangeSlaveClusters.getUpperBound() + 1, rangeSlaveClusters.getUpperBound() + 1);
                    }

                    for (int i = 0; i < clusters.length; i++) {
                        try {
                            slaves[i].join();
                        } catch (InterruptedException ex) {
                            amnesia.config.DebugOutput.exception(ex);
                            amnesia.config.DebugOutput.exception(ex);
                        }
                    }
                    this.diskData.executeAnonymizedClusterBatch(clusterRecords);
                }

            }
            this.diskData.deleteDB();
            this.diskData.closeConnection();
            amnesia.config.DebugOutput.println("Total clusters tree " + totalClusters);
        }
        amnesia.config.DebugOutput.println("Total clusters database " + this.diskClusters.numOfClusters());
    }

    @Override
    public Object getResultSet() {
        return null;
    }

    @Override
    public Graph getLattice() {
        throw new UnsupportedOperationException("Not supported yet."); //To change body of generated methods, choose Tools | Templates.
    }

    @Override
    public boolean isAnonymousResult(GridNode node) {
        throw new UnsupportedOperationException("Not supported yet."); //To change body of generated methods, choose Tools | Templates.
    }

}
