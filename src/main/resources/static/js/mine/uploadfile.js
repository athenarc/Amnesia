/*
 * What the pages of Amnesia do. The calls to the back end and the elements are made with js/amnesia.js.
 *
 * Cell values, column names and hierarchy names come from datasets and must never be interpreted as HTML or script:
 * they are put in the page only with make(), as text or as properties.
 */
'use strict';

// ---- Every page ---------------------------------------------------------------------------

/** The parts that are the same in every page. They are files of Amnesia, not data. */
function loadhtml() {
    [["version_noti", "version_title.html"], ["copyrights", "copyrights.html"]].forEach(([id, file]) => {
        const place = document.getElementById(id);
        if (place) {
            fetch(file).then((response) => response.text()).then((text) => {
                place.replaceChildren(...new DOMParser().parseFromString(text, "text/html").body.childNodes);
            }, () => {});
        }
    });
}

/** The steps of the side menu that are done. */
function getHighlightSteps() {
    call("highlightsteps").then((done) => {
        if (done.Status !== "SUCCESS") {
            return;
        }
        const steps = { source: done.data, sol_graph: done.graph, hierarchy_step: done.hier, algorithms: done.algo, anonymized: done.anonData, results: done.data && done.anonData };
        Object.entries(steps).forEach(([id, value]) => {
            document.getElementById(id)?.classList.toggle("myhighlight", value === 1);
        });
    }, () => {});
}

function restart() {
    call("restart").then(() => { window.location = "index.html"; }, problem("Amnesia's engine did not answer. Close Amnesia and start it again."));
}

/** What the back end answers when it does not do something: "refused:" and the reason. */
function refusal(answer) {
    return answer.startsWith("refused:") ? answer.substring("refused:".length) : null;
}

/** When the back end fails, it may have started a new session. */
function problemAndLeave(text, page) {
    const tell = problem(text);
    return (error) => {
        tell(error);
        if (error.status) {
            window.location = page;
        }
    };
}

// ---- Tables -------------------------------------------------------------------------------

function tableHead(table, cells) {
    document.getElementById(table).replaceChildren(make("thead", {}, make("tr", {}, ...cells)));
}

const nowrap = { style: "white-space:nowrap;" };

/**
 * A table whose records come from the back end, a page at a time. load({ start, length }) calls the back end; its
 * answer has the records in the field `data`, or in the given one.
 */
function serverTable(table, names, load, { field = "data", failed, ...options }) {
    const shown = new DataTable("#" + table, {
        ...noHtml,
        processing: true,
        serverSide: true,
        ordering: false,
        ajax({ draw, start, length }, done) {
            const fail = (error) => {
                // Not processing(false): it does nothing before the end of a page that was asked for.
                shown.table().container().querySelector(".dt-processing").style.display = "none";
                shown.table().body().replaceChildren(); // not the records of another page
                failed(error);
            };
            load({ start, length }).then((answer) => {
                if (answer) {
                    done({ draw, recordsTotal: answer.recordsTotal, recordsFiltered: answer.recordsFiltered, data: answer[field] || [], answer });
                }
                else {
                    fail({ status: 200 });
                }
            }, fail);
        },
        columns: names.map((name) => ({
            data: (row) => row[name], // not the name itself: a dot or a bracket in it is read as a path
            defaultContent: "",
            render: cellOf
        })),
        language: { lengthMenu: "Show _MENU_ entries", paginate: { previous: "Previous", next: "Next" } },
        layout: { topStart: "pageLength", topEnd: null, bottomStart: "info", bottomEnd: { paging: { type: "simple_numbers" } } },
        ...options
    });
    return shown;
}

/** What makes DataTables write values as HTML: its search (values with &), and the width of the columns. */
const noHtml = { searching: false, autoWidth: false };

/** DataTables writes a text as HTML, so what it shows is given as a node. */
function cellOf(value, type) {
    return type === "display" ? document.createTextNode(value ?? "") : value;
}

// ---- Files --------------------------------------------------------------------------------

function uploadfile(id) {
    const field = document.getElementById(id);
    const file = field.files[0];
    if (!file) {
        return;
    }
    const send = () => sendFile(id, field, file);
    if (id !== "datafile") {
        send();
        return;
    }
    call("getcolumnnames").then((dataset) => {
        if (dataset && !confirm("The new dataset will replace the one that is loaded. Continue?")) {
            field.value = ""; // the same file can be chosen again
            return;
        }
        send();
    }, send);
}

function sendFile(id, field, file) {
    // In small letters: DATA.CSV is a .csv too (Windows does not tell them apart, and old programs write capitals).
    const type = file.name.includes(".") ? file.name.split(".").pop().toLowerCase() : null;
    if (type !== null && type !== "csv" && type !== "txt" && !(id === "hierarchy" && type === "json")) {
        alert("Amnesia can load only .csv and .txt files.");
        busy(false);
        return;
    }

    const isData = id === "datafile";
    const form = new FormData();
    form.append("file", file);
    form.append("path", null);
    form.append("data", isData);
    const failed = (error) => {
        const what = isData ? "dataset" : "file";
        problem(error.status ? "The " + what + " could not be loaded." : "The file could not be sent to Amnesia's engine. It may be too large.")(error);
    };
    busy(true);
    call("upload", form).then((result) => {
        if (!result) {
            failed({ status: 200 });
            return;
        }
        if (!result.success) {
            alert((isData ? "uploadfile:" : "") + result.problem);
        }
        if (isData) {
            busy(false);
            window.location.href = "mywizard.html";
        }
        else if (id === "anonrules") {
            loadRules(field, file.name);
        }
        else {
            loadHierarchy(file.name);
        }
    }, failed);
}

function loadRules(field, filename) {
    call("loadanonymizationrules", { filename }).then((why) => {
        if (why) { // why the rules cannot be used: nothing was anonymized
            alert(why);
            busy(false);
            field.value = "";
        }
        else {
            window.location.href = "myresults.html";
        }
    }, problem("The anonymization rules could not be loaded."));
}

function loadHierarchy(filename) {
    call("loadhierarchy", { filename }).then((result) => {
        if (result === "error") {
            busy(false);
            alert("Dates need a range hierarchy. This file has a distinct hierarchy of dates.");
        }
        else if (refusal(result) !== null) {
            alert(refusal(result));
            busy(false);
        }
        else {
            window.location.href = "myhier.html";
        }
    }, problemAndLeave("The hierarchy could not be loaded.", "index.html"));
}

/** Saves the file that a call returns. The page stays: only an answer that is not a file is opened in the frame. */
function saveFile(address) {
    const frame = make("iframe", { hidden: true, src: address });
    frame.onload = () => {
        const reason = reasonIn(frame);
        frame.remove();
        alert(reason ? `The file could not be saved.\n${reason}` : "The file could not be saved.");
    };
    document.body.append(frame);
}

/** Why the back end did not give the file, if it said so. */
function reasonIn(frame) {
    try {
        const answer = frame.contentDocument;
        return JSON.parse((answer.querySelector("pre") || answer.body).textContent).Message || "";
    }
    catch {
        return ""; // not an answer of the back end
    }
}

function saveDataset() {
    saveFile("action/savedataset");
}

function saveHierarchy() {
    saveFile("action/savehierarchy");
}

function saveAnonymizeDataset() {
    saveFile("action/saveanonymizedataset?spreadsheet=" + document.getElementById("spreadsheet").checked);
}

function saveAnonumizationRules() {
    saveFile("action/savenonymizationrules");
}

// ---- The wizard of a dataset --------------------------------------------------------------

/** The first lines of the file. */
function getexampledataset() {
    call("getexampledataset").then((lines) => {
        if (!lines) {
            return;
        }
        const table = document.getElementById("exampledataset");
        const row = (tag, text) => make("tr", {}, make(tag, {}, text));
        table.replaceChildren(
            make("thead", {}, row("th", lines[0])),
            make("tbody", {}, ...lines.slice(1).map((line) => row("td", line))));
    }, (error) => {
        if (error.status === 400 && error.reason) {
            // A file that Amnesia cannot read (it is not UTF-8) is refused with what to do. Nothing of it is loaded:
            // the user chooses another file.
            busy(false);
            alert(error.reason);
            window.location = "index.html";
        }
        else {
            problem("Load a dataset first.")(error);
        }
    });
}

/** The columns of the file and their types, with the first records. */
function getsmalldataset() {
    const del = document.getElementById("delimiter").value;
    const datatype = document.getElementById("datatype").value;
    const delset = document.getElementById("delimiterset").value;

    if (del === "") {
        alert("Enter the delimiter.");
        return;
    }
    busy(true);
    call("getsmalldataset", { del, datatype, delset }).then((result) => {
        if (!result) {
            busy(false);
            alert("Parsing Problem in Dataset.");
            restart();
            return;
        }
        if (result.errorMessage === "1") {
            alert("A row has a different number of values than the first row (the names of the columns). Check the delimiter.");
            window.location.href = "index.html";
            return;
        }
        document.getElementById("smalldataset").replaceChildren(...(datatype === "set" ? setPreview(result) : tablePreview(result)));
        busy(false);
    }, (error) => {
        problem("The dataset could not be loaded.")(error);
        window.location = "index.html";
    });
}

function tablePreview(result) {
    const head = result.columnNames.map((name, i) => make("th", nowrap,
        name + " ", make("input", { type: "checkbox", id: "check" + i, className: "i-checks", checked: true, defaultChecked: true })));
    // The types take the place of the first record.
    const typeList = (j) => make("select", { style: "width:auto;", className: "form-control", name: "vartype", id: "type" + j },
        ...result.typeArr[j].map((type) => new Option(type.replace("double", "decimal"))));
    const rows = result.smallDataSet.map((row, i) => make("tr", {}, ...row.map((value, j) => make("td", {}, i === 0 ? typeList(j) : value))));
    return [make("thead", {}, make("tr", {}, ...head)), make("tbody", {}, ...rows)];
}

function setPreview(result) {
    const row = (tag, value) => make("tr", {}, make(tag, {}, String(value)));
    const [first, ...others] = result.smallDataSet;
    return [make("thead", {}, row("th", first)), make("tbody", {}, ...others.map((record) => row("td", record[0])))];
}

/** A table with a set has exactly one set. The message if it does not, or else an empty text. */
function setColumnsProblem() {
    const sets = [...document.querySelectorAll("#smalldataset select[name=vartype]")]
        .filter((type, j) => type.value === "set" && document.getElementById("check" + j).checked).length;
    if (sets === 0) {
        return "Choose the type \"set\" for the column that has the set.";
    }
    return sets === 1 ? "" : "Only one column can have the type \"set\". Choose \"string\" for the others, or do not select them.";
}

/** Loads the dataset with the types that were chosen. */
function loaddataset(vartypes, checkColumns) {
    busy(true);
    if (vartypes == null) {
        window.location.href = "mydataset.html";
        return;
    }
    call("loaddataset", { vartypes, checkColumns }).then(() => {
        busy(false);
        window.location.href = "mydataset.html";
    }, problem("The dataset could not be loaded."));
}

function deleteDataset() {
    call("deletedataset").then(() => { window.location = "mydataset.html"; }, problem("The dataset could not be removed."));
}

// ---- Home page ----------------------------------------------------------------------------

/** What has been done, and what can be done next. */
function datahierexists() {
    const button = (look, text, icon, properties) => make("button", { type: "button", className: "btn " + look, ...properties },
        text + " ", make("i", { className: "fa " + icon }));
    const go = (look, text, page) => make("h3", {}, button(look, text, "fa-arrow-circle-o-right", { onclick: () => { window.location.href = page; } }));
    const hierarchy = (look, text) => make("h3", {}, button(look, text, "fa-upload", { onclick: () => document.getElementById("hierarchy").click() }));
    const loaded = () => make("h3", { className: "btn btn-success" }, "The dataset is loaded");
    const another = () => hierarchy("btn-success", "Load Another Hierarchy");

    const states = {
        data: () => [loaded(), hierarchy("btn-warning", "Load Hierarchy")],
        data_hier: () => [loaded(), another(), go("btn-warning", "Proceed to Algorithms", "myalgorithms.html")],
        data_hier_algo: () => [loaded(), another(), go("btn-success", "Proceed to Algorithms", "myalgorithms.html"),
            go("btn-warning", "Proceed to Solution Graph", "mysolutiongraph.html")],
        data_hier_algo_solution: () => [loaded(), another(), go("btn-success", "Proceed to Algorithms", "myalgorithms.html"),
            go("btn-success", "Proceed to Solution Graph", "mysolutiongraph.html"), go("btn-warning", "Proceed to Results", "myresults.html")]
    };

    call("getdashboard").then((state) => {
        const place = document.getElementById("messagedashboard");
        if (states[state]) {
            show("drop-area", false);
            place.replaceChildren(...states[state]());
        }
        else {
            const upload = make("button", { type: "button", className: "btn btn-warning" },
                "Upload sensitive data", make("i", { className: "fa fa-upload", style: "margin-left: 3%;" }));
            upload.dataset.bsTarget = "#destpopup";
            upload.dataset.bsToggle = "modal";
            place.replaceChildren(upload);
        }
    }, problem("The home page could not be loaded."));
}

/** The file that is dropped on the area, or chosen with a click on it. Another one replaces it, and Upload sends it. */
function dropArea() {
    const area = document.getElementById("drop-area");
    const field = document.getElementById("dropfile");
    let file = null;

    function keep(chosen) {
        if (!chosen) {
            return;
        }
        file = chosen;
        area.querySelector(".drop-message, .drop-file").replaceWith(make("div", { className: "drop-file" },
            make("div", {}, file.name), make("strong", {}, sizeOf(file.size))));
    }

    area.addEventListener("click", (e) => {
        if (e.target.tagName !== "BUTTON" && e.target !== field) {
            field.value = ""; // the same file can be chosen again
            field.click();
        }
    });
    field.addEventListener("change", () => keep(field.files[0]));
    area.addEventListener("dragover", (e) => {
        e.preventDefault();
        area.classList.add("drop-here");
    });
    area.addEventListener("dragleave", (e) => {
        if (!area.contains(e.relatedTarget)) {
            area.classList.remove("drop-here");
        }
    });
    area.addEventListener("drop", (e) => {
        e.preventDefault();
        area.classList.remove("drop-here");
        keep(e.dataTransfer.files[0]);
    });
    area.querySelector("button").addEventListener("click", () => {
        if (file) {
            sendFile("datafile", field, file);
        }
        else {
            alert("Drop a file here, or click to choose one.");
        }
    });
}

/** 12 b, 3.4 KB, 5 MB */
function sizeOf(bytes) {
    const units = ["b", "KB", "MB", "GB"];
    const i = Math.min(Math.floor(Math.log10(Math.max(bytes, 1)) / 3), 3);
    return Number((bytes / 1000 ** i).toFixed(1)) + " " + units[i];
}

// ---- The dataset --------------------------------------------------------------------------

function getdataset() {
    const withoutDataset = () => ["gotohier", "checkanonymization"].map((id) => document.getElementById(id)).filter(Boolean).forEach((button) => { button.disabled = true; });

    call("getattrtypes").then((dataset) => {
        if (!dataset) {
            withoutDataset();
            return;
        }
        if (dataset.pseudoanonymized) {
            ["saveDataverse", "saveZenodo", "saveLocal"].forEach((id) => show(id, true));
        }

        const canMask = window.location.pathname.split("/").pop() === "mydataset.html" && "biggerSample" in dataset;
        tableHead("dataset", dataset.columnNames.map((name, i) => {
            if (canMask && dataset.colNamesType[i] === "string") {
                return make("th", nowrap, make("div", { className: "mycenter" },
                    make("span", { style: "display:inline-block; margin-right:2%;" }, name), " ",
                    make("button", { type: "button", className: "btn btn-primary btn-sm btn-pseudo", id: "masking", onclick: () => makeMask(name, i, dataset.biggerSample[i]) }, "Masking")));
            }
            return make("th", nowrap, make("p", { style: "margin-top:5px;" }, name));
        }));

        if (dataset.dataType === "disk") {
            show("anonrulesBtn", false);
        }
        else if (dataset.dataType === "setdata") {
            show("masking", false);
        }
        serverTable("dataset", dataset.columnNames, (page) => call("getdataset", page), { failed: problem("The dataset could not be loaded.") });
    }, (error) => {
        withoutDataset();
        problem("Load a dataset first.")(error);
    });
}

// ---- Masking ------------------------------------------------------------------------------

/** The dialog that masks a column, with the characters of one of its values. */
function makeMask(colname, col_idx, sample) {
    if (!sample) {
        alert("Column " + colname + " has no values on this page.");
        return;
    }
    document.getElementById("positions").replaceChildren(...sample.split("").map((character, i) => make("input", {
        type: "text", className: "form-control input-digit", readOnly: true, id: "charmask" + i, value: character, onclick: () => change_char(i, character)
    })));

    const close = make("button", { type: "button", className: "btn btn-white" }, "Close");
    close.dataset.bsDismiss = "modal";
    document.getElementById("modal-buttons").replaceChildren(close, " ",
        make("button", { type: "button", className: "btn btn-w-m btn-primary", onclick: () => saveMask(col_idx) },
            "Save ", make("i", { className: "fa fa-server", style: "margin-left: 2%;" })));
    document.getElementById("charmask").value = "";
    document.getElementById("charmask").disabled = false;
    document.getElementById("masking_opt").selectedIndex = 0;
    changeMaskOpt(document.getElementById("masking_opt"));
    dialog("maskpopup").show();
}

/** Prefix and suffix, or a regular expression. */
function changeMaskOpt(choice) {
    show("regex_mask", choice.selectedIndex === 2);
    show("simple_mask", choice.selectedIndex !== 2);
}

/** A click on a character of the value: it is masked, or not any more. */
function change_char(pos, original) {
    const mask = document.getElementById("charmask");
    mask.disabled = true;
    if (mask.value.trim() === "") {
        mask.disabled = false;
        show("maskwarning", true);
        return;
    }
    const character = document.getElementById("charmask" + pos);
    character.value = character.value !== mask.value ? mask.value : original;
}

function saveMask(column) {
    const option = document.getElementById("masking_opt").selectedIndex;
    const saved = () => {
        busy(false);
        window.location.reload();
    };

    if (option === 2) {
        const regex = document.getElementById("regexval").value.replace(/\s/g, "");
        const char = document.getElementById("charmaskregex").value;
        if (char.trim() === "") {
            document.getElementById("charmask").disabled = false;
            show("maskwarningregex", true);
            return;
        }
        if (regex === "") {
            show("regexwarning", true);
            return;
        }
        busy(true);
        call("saveregex", { column, regex, char }).then(saved, problem("The mask could not be saved."));
    }
    else {
        const char = document.getElementById("charmask").value;
        const characters = [...document.querySelectorAll("#positions > input")];
        const masked = characters.flatMap((character, i) => (character.value === char ? [i] : []));
        // A suffix is counted from the end.
        const positions = option === 0 ? masked : masked.map((i) => characters.length - 1 - i);
        busy(true);
        call("savemask", { column, positions: JSON.stringify(positions), char, option: option === 0 ? "prefix" : "suffix" })
            .then(saved, problem("The mask could not be saved."));
    }
    dialog("maskpopup").hide();
}

// ---- Hierarchies --------------------------------------------------------------------------

function getDataType() {
    call("getdatatype").then((datatype) => {
        if (datatype !== "tabular") {
            show("demographicBtn", false);
        }
    }, problem("Something went wrong. Please try again."));
}

/** The list of the hierarchies, and the graph of the selected one. */
function getHierarchies() {
    call("getselectedhier").then((selectedhier) => {
        if (selectedhier === "") {
            const next = document.getElementById("gotoalgo");
            if (next) {
                next.disabled = true;
            }
            show("remove", false);
            return;
        }
        call("gethierarchies", { selectedhier }).then((hierarchies) => {
            const list = document.getElementById("hierarchylist");
            list.replaceChildren(...hierarchies.map((hierarchy) => new Option(hierarchy.id)));
            list.onchange = () => gethiergraph(list.value);
            gethiergraph(hierarchies[0].id);
            show("remove", true);
        }, problem("The hierarchy " + selectedhier + " could not be loaded."));
    }, problem("The list of hierarchies could not be loaded."));
}

function removeHierarchy() {
    call("removehierarchy").then((result) => {
        if (result === "no") {
            alert("There is no hierarchy to remove.");
        }
        else {
            window.location.reload();
        }
    }, problem("The hierarchy could not be removed."));
}

/** The dialog for a demographic hierarchy. */
function getCountries() {
    call("getdemographicinfo").then((info) => {
        if (!info) {
            return;
        }
        [["demographic-age", "countries-age", info.Age], ["demographic-zip", "countries-zip", info.ZipCode]].forEach(([place, id, countries]) => {
            document.getElementById(place).replaceChildren(
                make("div", { className: "col-xl-2" }, make("label", { style: "display: inline-block;", className: "control-label" }, "Countries")),
                make("div", { className: "col-xl-10" }, make("select", { id, className: "form-control" }, ...countries.map((country) => new Option(country, country)))));
        });
        dialog("demogrpopup").show();
    }, problem("The demographic hierarchy could not be generated."));
}

function generateDemHier() {
    const hier = document.getElementById("hierType").value;
    const isAge = hier === "age";
    const country = document.getElementById(isAge ? "countries-age" : "countries-zip").value;
    const nodeType = isAge ? document.getElementById("age-type").value : "string";
    const text = "The demographic hierarchy for " + country + " could not be generated.";
    call("generatedemographichierarchy", { hier, country, nodeType }).then((result) => {
        if (result === "OK") {
            window.location.href = "myhier.html";
        }
        else {
            alert(refusal(result) ?? text);
        }
    }, problemAndLeave(text, "index.html"));
}

/** Makes a hierarchy for a column (the wizard of the hierarchies). */
function autogenerate(typehier, vartype, onattribute, step, sorting, hiername, fanout, limits, months, days, years, length) {
    call("autogeneratehierarchy", { typehier, vartype, onattribute, step, sorting, hiername, fanout, limits, months, days, years, length }).then((result) => {
        if (refusal(result) !== null) {
            alert(refusal(result));
            return;
        }
        window.location.href = "myhier.html";
    }, problemAndLeave("The hierarchy could not be generated.", "index.html"));
}

/** dd/mm/yyyy, mm/yyyy or yyyy, as mm/dd/yyyy: the first day (start) or the last one. */
function convertDate(date, start) {
    const parts = date.split("/");
    const two = (number) => (number.length === 1 ? "0" + number : number);
    if (parts.length > 2) {
        return two(parts[1]) + "/" + two(parts[0]) + "/" + parts[2];
    }
    if (parts.length === 1) {
        return (start ? "01/01/" : "12/31/") + parts[0];
    }
    const month = two(parts[0]);
    const year = parts[1];
    if (start) {
        return month + "/01/" + year;
    }
    const leap = (year % 4 === 0 && year % 100 !== 0) || year % 400 === 0;
    const days = { 2: leap ? 29 : 28, 4: 30, 6: 30, 9: 30, 11: 30 };
    return month + "/" + (days[Number(month)] || 31) + "/" + year;
}

/** Why a value or range cannot be under the given range, or else null. */
function rangeProblem(parent, child) {
    const from = parent.split("-");
    const to = child.split("-");
    const time = (text, start) => new Date(convertDate(text, start)).getTime();
    const limits = (parts, dates) => (dates ? [time(parts[0], true), time(parts[1], false)] : [parseInt(parts[0]), parseInt(parts[1])]);
    if (child === "(null)") {
        return null;
    }
    if (/[a-z]/i.test(child)) {
        return "A range takes numbers, not letters.";
    }
    const outside = "The range of the new node must lie within the range of its parent.";
    if (to.length < 2) {
        return outside;
    }
    const dates = to[0].includes("/") || from[0].includes("/");
    const [toStart, toEnd] = limits(to, dates);
    const [fromStart, fromEnd] = limits(from, dates);
    return toEnd > fromEnd || toStart < fromStart ? outside : null;
}

/** The graph of a hierarchy, in which it can be edited. */
function gethiergraph(hiername) {
    const get = (node, level) => call("gethiergraph", { hiername, node, level });

    get("null", 0).then((result) => {
        const nodes = new vis.DataSet(result.nodeList);
        const edges = new vis.DataSet(result.edgeList);
        const demographic = result.type.includes("demographic");
        const byId = (id) => document.getElementById(id);
        const labeled = (label) => nodes.get({ filter: (node) => node.label === label });
        let action;
        if (demographic) {
            show("saveHier", false);
        }

        function showGraph(graph) {
            nodes.clear();
            edges.clear();
            nodes.add(graph.nodeList);
            edges.add(graph.edgeList);
        }

        function closeEditor() {
            byId("saveButton").onclick = null;
            byId("cancelButton").onclick = null;
            byId("network-popUp").style.display = "none";
        }

        function openEditor(title, data, callback, cancel) {
            byId("operation").textContent = title;
            byId("node-label").value = data.label;
            byId("saveButton").onclick = () => save(data, callback);
            byId("cancelButton").onclick = cancel;
            byId("network-popUp").style.display = "block";
        }

        function addNode(data, callback) {
            action = "add";
            data.level = 0;
            openEditor("Add Node", data, callback, closeEditor);
        }

        function editNode(data, callback) {
            action = "edit";
            openEditor("Edit Node", data, callback, () => {
                closeEditor();
                callback(null);
            });
        }

        function save(data, callback) {
            const label = byId("node-label").value;
            data.label = label;
            closeEditor();
            if (label.includes("-") && /[a-z]/i.test(label) && label !== "(null)") {
                alert("A range takes numbers, not letters.");
                window.location.reload();
                return;
            }
            if (labeled(label).length > 0) {
                if (action === "edit") {
                    alert("This value is already in the hierarchy.");
                }
                else {
                    confirm("This value is already in the hierarchy.");
                }
                callback(null);
                return;
            }
            if (action === "edit") {
                call("editnodehier", { oldnode: nodes.get(data.id).label, newnode: label, hiername })
                    .then(() => {}, problem("The node could not be changed."));
            }
            callback(data);
        }

        function deleteNode(data, callback) { // vis wants a function with two parameters
            const id = network.getSelectedNodes()[0];
            const below = edges.get({ filter: (edge) => edge.from === id });
            call("deletenodehier", { deletenode: nodes.get(id).label, hiername }).then((answer) => {
                if (!answer.includes("OK")) {
                    alert(answer);
                    return;
                }
                nodes.remove(id);
                below.forEach((edge) => {
                    edges.remove(edge.id);
                    nodes.remove(edge.to);
                });
            }, problem("The node could not be deleted."));
        }

        function addEdge(data, callback) {
            const parent = nodes.get(data.from);
            const child = nodes.get(data.to);
            const why = parent.label.includes("-") ? rangeProblem(parent.label, child.label) : null;
            if (why) {
                alert(why);
                return;
            }
            if (edges.get({ filter: (edge) => edge.to === data.to }).length > 0) {
                alert("A node cannot be moved there.");
                return;
            }
            nodes.update({ id: data.to, text: child, level: parent.level + 1 });
            callback(data);
            call("addnodehier", { newnode: child.label, parent: parent.label, hiername }).then((answer) => {
                if (answer !== "ok") {
                    alert(answer);
                }
                get(parent.label, parent.level).then(showGraph,
                    problem("The node could not be added."));
            }, problemAndLeave("The node could not be added.", "myhier.html"));
        }

        const network = new vis.Network(byId("hiergraph"), { nodes, edges }, {
            layout: { hierarchical: { enabled: true, direction: "UD", sortMethod: "directed" } },
            physics: { enabled: false },
            interaction: { navigationButtons: true },
            manipulation: { enabled: !demographic, addNode, editNode, deleteNode, addEdge }
        });

        network.on("doubleClick", (properties) => {
            const node = nodes.get(properties.nodes.toString());
            if (node) { // not between the nodes
                get(node.label, node.level).then(showGraph, problem("The children of the node could not be loaded."));
            }
        });
    }, problem("The hierarchy could not be loaded."));
}

// ---- Algorithms ---------------------------------------------------------------------------

/** The columns of the dataset, each with the hierarchies that it can have. */
function getrelations() {
    call("getattrtypes").then((dataset) => {
        if (!dataset) {
            return;
        }
        call("gethierarchies", { selectedhier: "null" }).then((answer) => {
            const hierarchies = answer || [];
            const form = document.getElementById("relations");
            form.replaceChildren(...dataset.columnNames.map((name, i) => {
                const type = dataset.colNamesType[i];
                const fitting = hierarchies.filter((hierarchy) => hierarchy.type === type || (type === "set" && hierarchy.type === "string"));
                return make("div", { className: "form-group" },
                    make("label", { className: "col-md-2 control-label" }, name),
                    make("div", { className: "col-md-10" }, make("select", { className: "relation" + i + " form-control" },
                        new Option(""), ...fitting.map((hierarchy) => new Option(hierarchy.id, hierarchy.id)))));
            }));

            form.addEventListener("click", () => {
                const color = boundHierarchies().some(Boolean) ? "grey" : "red";
                document.getElementById("algovalid").style.color = color;
                form.style.color = color;
            });
        }, problem("The columns of the dataset could not be loaded."));
    }, problem("The names of the hierarchies could not be loaded."));
}

/** The hierarchy of each column, or an empty text. */
function boundHierarchies() {
    return [...document.querySelectorAll("#relations select")].map((list) => list.value);
}

/** A whole number between the limits of the field, which shows it. */
function numberIn(selector) {
    const field = document.querySelector(selector);
    const number = Math.round(Number(field.value)) || 0;
    field.value = Math.min(Number(field.max), Math.max(Number(field.min), number));
    return field.value;
}

function algorithmExecution() {
    const k = numberIn(".kchoice");
    const algo = document.querySelector(".algorithm").value;
    const m = algo === "apriori" || algo === "mixedapriori" ? numberIn(".mchoice") : 0;
    const bound = boundHierarchies();

    const set = document.getElementById("setcolumn").value;
    if (set !== "" && bound[Number(set.split("_")[1])] === "") {
        alert("Choose a hierarchy for the set-valued column.");
        return;
    }
    if (!bound.some(Boolean)) {
        document.getElementById("algovalid").style.color = "red";
        alert("Choose a hierarchy for at least one attribute.");
        return;
    }

    busy(true);
    call("algorithmexecution", { k, m, algo, relations: bound.join(",") }).then((result) => {
        busy(false);
        if (result === "memory problem") {
            alert("There is not enough memory for this dataset.");
            restart();
        }
        else if (result === "noresults") {
            alert("The dataset is already " + k + "-anonymous: nothing needs to be generalized.");
        }
        else if (refusal(result) !== null) {
            alert(refusal(result));
        }
        else if (result.toLowerCase().includes("hierarchy")) {
            alert(result);
        }
        else if (result === "wrong") {
            alert("The algorithm stopped with an error.");
        }
        else {
            if (result.startsWith("suppressed:")) {
                alert(result.substring("suppressed:".length) + " record(s) were suppressed: they are too few to form a group of "
                    + k + " and are not in the anonymized dataset.");
            }
            const oneSolution = ["apriori", "mixedapriori", "clustering", "demographic"].includes(algo);
            window.location = oneSolution ? "myresults.html" : "mysolutiongraph.html";
        }
    }, problem("The algorithm stopped with an error."));
}

/** The algorithm for the type of the dataset: its name, and what k (and m) mean. Only k (and m) are chosen. */
function getProperAlgorithm() {
    const km = () => ["k", make("sup", {}, "m"), "-anonymity"];
    const k = "Every record will have the same quasi-identifier values as at least k \u2212 1 other records.";
    const kmHelp = "Every combination of up to m values will appear in at least k records.";
    const kinds = {
        set: { value: "apriori", title: km(), m: true, k: kmHelp },
        relset: { value: "mixedapriori", title: km(), m: true, k: kmHelp },
        disk: { value: "clustering", title: ["k-anonymity (disk-based clustering)"], k },
        demographic: { value: "demographic", title: ["k-anonymity with demographic hierarchies"],
            k: "Every record will match at least k people of the population, according to the demographic data." },
        other: { value: "pFlash", title: ["k-anonymity"], k }
    };
    call("getproperalgorithm").then((type) => {
        const kind = kinds[type] || kinds.other;
        document.getElementById("mlabel").style.visibility = kind.m ? "visible" : "hidden";
        show("mlabel", !!kind.m);
        document.getElementById("algoselection").value = kind.value;
        document.getElementById("algorithm_title").replaceChildren(...kind.title);
        document.getElementById("khelp").textContent = kind.k;
    }, () => {});
}

function getSetValuedColumn() {
    call("getsetvaluedcolumn").then((column) => {
        if (!column.includes("none")) {
            document.getElementById("setcolumn").value = column;
        }
    }, () => {});
}

// ---- Solution graph -----------------------------------------------------------------------

var network; // the graph of the solutions

/** "[1, 12]" is the solution "1,12". (It was read one character at a time, as "1,1": another solution.) */
function solutionOfLabel(label) {
    return label.replace(/[\[\]\s]/g, "");
}

/** A link to a page of Amnesia, in a sentence. */
function pageLink(text, href) {
    return make("a", { href, className: "alert-link" }, text);
}

/**
 * Without a graph the page was an empty box, with nothing about the reason: it says why there is no graph, and
 * what to do.
 */
function noGraph() {
    const tell = (...parts) => {
        const note = document.getElementById("noGraph");
        note.replaceChildren(...parts);
        note.hidden = false;
        document.getElementById("solgraph").hidden = true;
    };
    const algorithms = () => pageLink("Algorithms", "myalgorithms.html");
    const results = () => pageLink("Results", "myresults.html");
    call("checkdatasetsexistence").then((exist) => {
        if (exist.originalExists !== "true") {
            tell("There is no solution graph yet. Load a dataset first: start with the ", pageLink("Anonymization Wizard", "index.html"), ".");
        }
        else if (exist.result === "check") {
            tell("There is no solution graph: the anonymization check was applied, and its result is the dataset without the suppressed records. It is in ",
                results(), ". For a graph of solutions, run an algorithm in ", algorithms(), ".");
        }
        else if (exist.result === "algorithm") {
            tell("There is no solution graph: the algorithm that ran gives a single result, not solutions to choose from. It is in ", results(), ".");
        }
        else if (exist.result === "rules") {
            tell("There is no solution graph: the anonymized dataset was made with imported rules. It is in ", results(), ".");
        }
        else if (exist.algorithm === null) {
            tell("There is no solution graph yet. Run an algorithm in ", algorithms(), ": the solutions of k-anonymity are the nodes of the graph.");
        }
        else {
            tell("There is no solution graph: the last run found no solutions. Run the algorithm again in ", algorithms(), ".");
        }
    }, () => tell("The solution graph could not be loaded."));
}

function getsolutiongraph() {
    call("getsolutiongraph", {}, "GET").then((result) => {
        if (!result || !result.nodeList || result.nodeList.length === 0) {
            noGraph();
            return;
        }
        // A new choice: the solution and the suppression of the previous one are forgotten. Only when there is a graph
        // to choose from: without one, opening this page deleted the result of the applied anonymization check.
        deleteSuppress();
        const nodes = new vis.DataSet(result.nodeList);
        const edges = new vis.DataSet(result.edgeList);
        const options = {
            layout: {
                hierarchical: {
                    sortMethod: 'directed',
                    levelSeparation: 150,
                    blockShifting: true,
                    edgeMinimization: true,
                    parentCentralization: true,
                    direction: 'DU',
                    enabled: true
                }
            },
            physics: {
                enabled: true,
                barnesHut: {
                    gravitationalConstant: -2000,
                    centralGravity: 0.3,
                    springLength: 95,
                    springConstant: 0.04,
                    damping: 0.09,
                    avoidOverlap: 0
                },
                forceAtlas2Based: {
                    gravitationalConstant: -50,
                    centralGravity: 0.01,
                    springConstant: 0.08,
                    springLength: 100,
                    damping: 0.4,
                    avoidOverlap: 0
                },
                repulsion: {
                    centralGravity: 0.2,
                    springLength: 200,
                    springConstant: 0.05,
                    nodeDistance: 100,
                    damping: 0.09
                },
                hierarchicalRepulsion: {
                    centralGravity: 1,
                    springLength: 100,
                    springConstant: 0.01,
                    nodeDistance: 150,
                    damping: 0.09
                },
                maxVelocity: 200,
                minVelocity: 0.1,
                solver: 'barnesHut',
                stabilization: {
                    enabled: true,
                    iterations: 1000,
                    updateInterval: 100,
                    onlyDynamicEdges: false,
                    fit: true
                },
                timestep: 0.5,
                adaptiveTimestep: true
            }
        };
        network = new vis.Network(document.getElementById('solgraph'), { nodes, edges }, options);

        function select(properties, text, selected) {
            const node = nodes.get(properties.nodes.toString());
            if (node) { // not between the nodes
                call("setselectednode", { selectednode: solutionOfLabel(node.label) }).then(selected, problem(text));
            }
        }

        // A double click is two clicks first: a click counts only if it does not become one.
        let click;
        network.on('click', (properties) => {
            clearTimeout(click);
            click = setTimeout(() => select(properties, "The solution could not be loaded.", () => dialog("popup").show()), 400);
        });
        network.on('doubleClick', (properties) => {
            clearTimeout(click);
            select(properties, "The anonymized dataset could not be loaded.", () => { window.location.href = "myresults.html"; });
        });
    }, problem("The solution graph could not be loaded."));
}

// ---- The anonymized dataset ---------------------------------------------------------------

/** A warning above the dataset: values without an imported rule. */
function showWarnings() {
    call("getrulesmessage", {}, "GET").then((message) => {
        document.getElementById("rulesmessage")?.remove();
        if (message) {
            document.querySelector(".wrapper-content").prepend(make("div", { className: "alert alert-warning", role: "alert", id: "rulesmessage" }, message));
        }
    }, () => {});
}

/** The preview of the anonymized dataset. */
function getAnonDataset() {
    showWarnings();
    busy(true);
    call("checkdatasetsexistence").then((exist) => {
        if (exist.originalExists === "true" && exist.anonExists === "true") {
            anonymizedSource(exist);
            call("getcolumnnames").then((dataset) => {
                if (dataset) {
                    showPreview(dataset.columnNames);
                }
                busy(false);
            }, problem("The anonymized dataset could not be loaded."));
            return;
        }
        nothingAnonymized(exist);
        busy(false);
    }, problem("There is no anonymized dataset."));
}

/**
 * Before a solution is chosen in the graph (or the check of the dataset is applied) there is no anonymized dataset:
 * the page says so, and offers nothing to save. It names the pages where the dataset is made, as links.
 */
function nothingAnonymized(exist) {
    document.querySelectorAll("#saveButtons button, #saveButtons input").forEach((control) => { control.disabled = true; });
    const note = document.getElementById("nothingAnonymized");
    if (note && exist.originalExists === "true") {
        if (exist.anonExists === "noalgo") {
            note.replaceChildren("There is no anonymized dataset yet. ", pageLink("Run an algorithm", "myalgorithms.html"), ", then choose a solution in the Solution Graph.");
        }
        else if (exist.graph) {
            note.replaceChildren("There is no anonymized dataset yet. Choose a solution in the ", pageLink("Solution Graph", "mysolutiongraph.html"), ".");
        }
        else {
            note.replaceChildren("There is no anonymized dataset: the last run found no solutions. Run the algorithm again in ", pageLink("Algorithms", "myalgorithms.html"), ".");
        }
        note.hidden = false;
    }
}

/**
 * What the anonymized dataset is, and where another one is made. The pages showed it with nothing about how it was
 * chosen, and testers looked for a field or a button to load it.
 */
function anonymizedSource(exist) {
    const place = document.getElementById("anonymizedSource");
    if (!place) {
        return;
    }
    const algorithms = (text) => make("a", { href: "myalgorithms.html" }, text);
    let text = "";
    let more = ""; // when the pointer is on the text
    let link = null;
    if (exist.result === "solution") {
        const levels = exist.solution.split(",");
        const columns = exist.solutionColumns || [];
        text = "Solution [" + levels.join(", ") + "] of the Solution Graph.";
        more = "The generalization level of each quasi-identifier: " + levels.map((level, i) => (columns[i] ?? "attribute " + (i + 1)) + " " + level).join(", ") + ".";
        link = make("a", { href: "mysolutiongraph.html" }, "Choose another");
    }
    else if (exist.result === "algorithm") {
        text = "The result of the algorithm, which gives a single one.";
        link = algorithms("Run it again");
    }
    else if (exist.result === "check") {
        text = "After the anonymization check: only records were suppressed.";
        more = "The records of the groups smaller than k were suppressed. No value was generalized.";
        link = algorithms("Run an algorithm");
    }
    else if (exist.result === "rules") {
        text = "Made with the imported anonymization rules.";
    }
    // The text is cut when it is longer than its line (many quasi-identifiers); the link is not.
    place.replaceChildren(make("span", { title: (text + " " + more).trim() }, text), ...(link ? [" ", link] : []));
}

function showPreview(names) {
    tableHead("anondataset", names.map((name) => make("th", nowrap, name)));
    const tell = problem("The anonymized dataset could not be loaded.");
    serverTable("anondataset", names, (page) => call("getanondataset", page), {
        field: "dataAnon",
        destroy: true,
        failed: (error) => error.status || tell(error) // there may be no anonymized dataset yet: then the table is empty
    });
    document.getElementById("anondataset").style.width = "100%";
}

/** The original and the anonymized dataset, next to each other. */
function getAnonAndSourceDataset() {
    showWarnings();
    busy(true);
    call("checkdatasetsexistence").then((exist) => {
        if (exist.algorithm === "clustering" || exist.diskData === "true" || exist.algorithm === "demographic") {
            show("rulesButton", false);
        }
        if (exist.algorithm === "flash") {
            show("infoloss", false);
        }
        if (exist.originalExists === "true" && exist.anonExists === "true") {
            anonymizedSource(exist);
            call("getcolumnnames").then((dataset) => {
                if (dataset) {
                    showBoth(dataset.columnNames);
                }
                busy(false);
            }, problem("The column names could not be loaded."));
            return;
        }
        nothingAnonymized(exist);
        if (exist.originalExists === "true") {
            getOriginalDataForResultsPage();
        }
        else {
            alert("Load a dataset first.");
        }
        busy(false);
    }, problem("Load a dataset first."));
}

function showBoth(names) {
    ["dataset1", "anondataset2"].forEach((table) => tableHead(table, names.map((name) => make("th", nowrap, name))));
    const original = originalTable(names, "The anonymized dataset could not be loaded.");
    // The anonymized dataset has no pages of its own: it shows those of the original one.
    const anonymized = serverTable("anondataset2", names, () => {
        const { start, length } = original.page.info();
        return call("getanondataset", { start, length });
    }, {
        field: "dataAnon",
        failed: problem("The anonymized dataset could not be loaded."),
        paging: false,
        info: false,
        rowCallback(row, values) {
            if (isSuppressed(values, this.api().ajax.json().answer.toSuppressJson)) {
                row.classList.add("suppressed");
            }
        }
    });
    original.on("page length", () => anonymized.draw());
}

function originalTable(names, text) {
    return serverTable("dataset1", names, (page) => call("getdataset", page), { failed: problem(text) });
}

/** `groups`: for some columns, the combinations of values that have to be suppressed. */
function isSuppressed(values, groups) {
    return Object.entries(groups || {}).some(([names, combinations]) => {
        const columns = names.split(",");
        return combinations.some((combination) => {
            const record = combination.toString().replace("[", "").replace("]", "").replace(/\s+/, "").split(",");
            return columns.every((column, j) => values[column] == record[j]);
        });
    });
}

/** Only the original dataset: there is no anonymized one. */
function getOriginalDataForResultsPage() {
    call("getcolumnnames").then((dataset) => {
        if (dataset) {
            tableHead("dataset1", dataset.columnNames.map((name) => make("th", nowrap, name)));
            originalTable(dataset.columnNames, "The dataset could not be loaded.");
        }
        else {
            alert("Load a dataset first.");
        }
    }, problem("Load a dataset first."));
}

/** The information loss is offered only if it can be calculated. */
function checkSuppression() {
    call("checksuppress").then((possible) => {
        if (possible) {
            document.getElementById("infoloss").hidden = false;
        }
    }, problem("Something went wrong. Please try again."));
}

function getInfoLoss() {
    busy(true);
    call("dataquality").then((result) => {
        const contexts = ["circularLoader", "circularLoaderTotal"].map((id) => document.getElementById(id).getContext("2d"));
        const { width, height } = contexts[0].canvas;
        const start = 4.72;
        let al = 0;
        [result.NCP, result.Total].forEach((loss, i) => {
            const percentage = (loss * 100).toFixed(2);
            const canvas = contexts[i];
            const timer = setInterval(() => {
                const diff = ((al / 100) * Math.PI * 2 * 10).toFixed(2);
                canvas.clearRect(0, 0, width, height);
                canvas.lineWidth = 17;
                canvas.fillStyle = "#C8C8C8";
                canvas.strokeStyle = "#C8C8C8";
                canvas.beginPath();
                canvas.arc(100, 100, 75, 0, 2 * Math.PI);
                canvas.stroke();

                canvas.lineWidth = 17;
                canvas.fillStyle = "#19aa8d";
                canvas.strokeStyle = "#19aa8d";
                canvas.textAlign = "center";
                canvas.font = "18px sans-serif";
                canvas.fillText(percentage + "%", width * .52, height * .5 + 5, width + 12);
                canvas.beginPath();
                canvas.arc(100, 100, 75, start, diff / 10 + start, false);
                canvas.stroke();
                if (al >= percentage) {
                    clearInterval(timer);
                }
                al++;
            }, 50);
        });
        busy(false);
        dialog("infoMetrics").show();
    }, problem("Something went wrong. Please try again."));
}

// ---- Statistics and suppression -----------------------------------------------------------

const PIE_COLORS = ["#2a6f97", "#e0a030", "#8fb8cf", "#b4483c", "#5a9a6f", "#7d6ba8", "#c98aa6", "#6b7f8c"];

/** The sizes of the groups. */
function drawPie(id, solutions, width) {
    const place = document.getElementById(id);
    const total = solutions.reduce((sum, part) => sum + Number(part.data), 0);
    const canvas = place.querySelector("canvas") || place.appendChild(make("canvas", {}));
    if (width) {
        Object.assign(place.style, { width, minHeight: "150px" });
    }
    place.style.display = "block";
    if (Chart.getChart(canvas)) {
        Chart.getChart(canvas).destroy();
    }
    new Chart(canvas, {
        type: "pie",
        data: {
            labels: solutions.map((part) => part.label),
            datasets: [{ data: solutions.map((part) => Number(part.data)), backgroundColor: PIE_COLORS }]
        },
        options: {
            animation: false,
            maintainAspectRatio: false,
            plugins: {
                legend: { display: false },
                tooltip: { // the percentage, and the values
                    displayColors: false,
                    callbacks: {
                        title: () => "",
                        label: (item) => Math.round(100 * item.raw / total) + "%, " + item.label
                    }
                }
            }
        }
    });
}

function setText(id, text) {
    document.getElementById(id).textContent = text;
}

/** How much must be suppressed for k, in words. */
function suppressionText(k, percentage) {
    return Number(percentage) === 0 ? "For k = " + k + ", no records need to be suppressed."
        : "For k = " + k + ", " + percentage + "% of the records must be suppressed.";
}

/** How much must be suppressed, or nothing (null). */
function showSuppression(text) {
    const place = document.getElementById("percentangeSuppress");
    place.textContent = text ?? place.textContent;
    place.style.visibility = text === null ? "hidden" : "visible";
}

function enable(id, enabled) {
    document.getElementById(id).disabled = !enabled;
}

/** The statistics of a solution: for all its columns, then for those that the user chooses. */
function getStatistics() {
    busy(true);
    show("solutionstatistics", false);
    call("findsolutionstatistics").then((attributes) => {
        const list = make("select", { className: "attrstatistics form-control" }, ...attributes.toString().split(",").map((name) => new Option(name, name)));
        const form = document.getElementById("attributestatistics");
        form.replaceChildren(make("div", { className: "form-group" },
            make("label", { className: "col-md-2 control-label" }, " Attributes:"),
            make("div", { className: "col-md-10" }, list)));

        let last; // the answers may come in another order
        function showStatistics(width) {
            const mine = list.value;
            last = mine;
            call("getsolutionstatistics", { selectedattributenames: mine }, "GET").then((statistics) => {
                if (last !== mine) {
                    return;
                }
                setText("percentagesolution", "The chart shows " + statistics.pagePercentage + "% of the records.");
                showSuppression(statistics.percentageSuppress != 0 ? suppressionText(statistics.k, statistics.percentageSuppress) : null);
                enable("suppressbutton", statistics.suppress !== false);
                if (width) {
                    enable("applysource", false);
                }
                drawPie("solutionstatistics", statistics.solutions, width);
                busy(false);
            }, problem("The statistics could not be loaded."));
        }

        showStatistics("90%");
        // Not "click": the list can be used with the keyboard too. Not addEventListener: this runs every time.
        form.onchange = () => {
            busy(true);
            show("solutionstatistics", false);
            showStatistics();
        };
    }, problem("The statistics of the solution could not be loaded."));
}

/** The columns that can be checked for anonymity, in the dialog. */
function getColumnNamesModal() {
    busy(true);
    call("getcolumnnames").then((dataset) => {
        busy(false);
        document.getElementById("checkattributes").replaceChildren(...dataset.columnNames.map((name, i) => make("div", { className: "i-checks" },
            make("label", {}, " ", make("input", { type: "checkbox", value: name, id: "checkattr" + i }), " ", make("i", {}), " " + name))));
    }, problem("The column names could not be loaded."));
}

/** Checks the columns that the user chose in the dialog. */
/** Apply in the check of the dataset: the dataset without the suppressed records is the result. */
function applyCheck() {
    call("applycheck").then(() => { window.location = "myresults.html"; }, problem("The suppression could not be applied."));
}

function getAttributesFromModal() {
    const boxes = [...document.querySelectorAll("#checkattributes input")];
    const numbers = boxes.flatMap((box, i) => (box.checked ? [i] : [])).join(",");
    const names = boxes.filter((box) => box.checked).map((box) => box.value).join(",");
    const kcheck = document.getElementById("Kcheck").value;

    enable("applysource", false);
    busy(true);
    call("checkdataset", { attributes: numbers }).then((k) => {
        call("getsourcestatistics", { kcheck, selectedattribute: numbers, selectedattributenames: names }, "GET").then((statistics) => {
            dialog("popupcheck").show();
            setText("ksourcedata", "For " + names.split(",").join(", ") + " the dataset is " + k + "-anonymous: the smallest group has " + k + " records.");
            setText("percentagesource", "The chart shows " + statistics.pagePercentage + "% of the records.");
            showSuppression(suppressionText(kcheck, statistics.percentageSuppress));
            drawPie("solutionsourcestatistics", statistics.solutions, "100%");
            enable("suppressbutton", statistics.suppress !== false);
            busy(false);
        }, problem("Choose k and at least one attribute."));
    }, problem("Load a dataset first."));
}

/** Suppresses the groups that are too small: of the dataset ("true") or of a solution ("false"). */
function suppressValues(source) {
    call("suppress").then((result) => {
        const isSource = source === "true";
        // No group is left. (The answer has the two parts of the chart also then, with no records: it was read as
        // "something is left", with an empty chart of 0% and an Apply that made an empty dataset.)
        const nothing = result.solutions.every((part) => Number(part.data) === 0);
        const text = nothing ? "All the records were suppressed: no group has k records. Nothing is left to apply."
            : "The chart shows " + result.pagePercentage + "% of the records.";
        const chart = isSource ? "solutionsourcestatistics" : "solutionstatistics";
        if (isSource && nothing) {
            document.getElementById("ksourcedata").style.visibility = "hidden";
        }
        setText(isSource ? "percentagesource" : "percentagesolution", text);
        if (nothing) {
            show(chart, false);
        }
        else {
            drawPie(chart, result.solutions, isSource ? "100%" : "90%");
        }
        enable("applysource", !nothing);
        enable("suppressbutton", false);
        showSuppression(null);
    }, problem("The records could not be suppressed."));
}

function deleteSuppress() {
    call("deletesuppress").then(() => {}, problem("The suppression could not be cancelled."));
}

// ---- Zenodo and Dataverse -----------------------------------------------------------------

/** What went wrong, in the words of the back end (for example, that online services are off), or else the given text. */
function onlineProblem(text) {
    return (error) => {
        busy(false);
        alert(error.message || text);
    };
}

/** The files of a service. */
function getFiles(action, fields, text, page, show) {
    busy(true);
    const tell = onlineProblem(text);
    const fail = (error) => {
        tell(error);
        window.location = page;
    };
    call(action, fields).then((answer) => {
        if (answer) {
            show(answer.data || []);
            busy(false);
        }
        else {
            fail({});
        }
    }, fail);
}

/** The files of a service, one in each row. A click chooses the file. */
function listFiles(table, columns, choose) {
    return (files) => {
        const body = make("tbody", {}, ...files.map((file) => make("tr", { onclick: () => choose(file) }, ...columns.map((column) => make("td", {}, file[column] ?? "")))));
        const list = document.getElementById(table);
        list.tBodies[0]?.remove();
        list.append(body);
    };
}

function saveToZenodo(url) {
    call("saveurltoreturn", { url }).then(() => { window.location = "myzenodosavewizard.html"; }, problem("The file was not saved in Zenodo."));
}

function saveToDataverse(url) {
    call("saveurltoreturn", { url }).then(() => { window.location = "mydataversesavewizard.html"; }, problem("The file was not saved in Dataverse."));
}

/** The token and the data must not travel in the clear. (The back end refuses it too.) */
function isSecureServer(server_url) {
    if (/^\s*https:\/\/[^\/]/i.test(server_url || "")) {
        return true;
    }
    alert("The address of the Dataverse server must start with https://");
    return false;
}

function getDataversefiles(usertoken, server_url, dataset_id) {
    if (!isSecureServer(server_url)) {
        return;
    }
    getFiles("getdataversefiles", { usertoken, server_url, dataset_id }, "Something went wrong. Please try again.", "index.html",
        listFiles("dataversefiles", ["fileName", "description", "categories", "type", "created", "filesize"], (file) => {
            call("loaddataversefile", { filename: file.fileName, type: file.type, size: file.filesize, usertoken, server_url }).then((result) => {
                if (result === "error") {
                    alert("Something went wrong. Please try again.");
                }
                else {
                    window.location = "mywizard.html";
                }
            }, onlineProblem("Something went wrong. Please try again."));
        }));
}

function getZenodoFiles(usertoken) {
    getFiles("getzenodofiles", { usertoken }, "The Zenodo token is not valid.", "index.html",
        listFiles("zenodofiles", ["fileName", "title", "keywords", "created", "modified", "filesize"], (file) => {
            call("loadzenodofile", { filename: file.fileName, title: file.title, usertoken })
                .then(() => { window.location = "mywizard.html"; }, onlineProblem("The file could not be loaded from Zenodo."));
        }));
}

/** The files of the user in Zenodo, the most similar first. */
function getSimilarZenodoFiles(usertoken, filename, title, keywords) {
    getFiles("getsimilarzenodofiles", { usertoken, filename, title, keywords }, "The Zenodo token is not valid.", "myzenodosavewizard.html", (files) => {
        new DataTable("#zenodosimilarfiles", {
            destroy: true,
            data: files,
            ...noHtml,
            paging: false,
            info: false,
            order: [[6, "desc"]],
            columns: ["fileName", "title", "keywords", "created", "modified", "filesize", "percentage"].map((data) => ({ data, defaultContent: "", render: cellOf }))
        });
    });
}

// Save in Zenodo or Dataverse: the user confirms what is sent, and sees the answer of the service.
var savingOnline = false;

function saveOnline(service, question, action, fields) {
    if (savingOnline) {
        return;
    }
    savingOnline = true;

    const failed = (error) => {
        savingOnline = false;
        alert(error.message || "The file was not saved in " + service + ".");
    };

    call("onlinesave").then((save) => {
        const text = "The " + save.content + " dataset (" + save.file + ") " + question;
        if (!confirm([text].concat(save.notes, "Continue?").join("\n\n"))) {
            savingOnline = false;
            return;
        }
        call(action, { confirmed: save.content, ...fields }).then((page) => {
            savingOnline = false;
            alert("The file was saved in " + service + ".");
            window.location = page;
        }, failed);
    }, failed);
}

function saveFileToZenodo(usertoken, author, affiliation, filename, title, description, contributors, keywords) {
    saveOnline("Zenodo", "will be published in Zenodo. Everyone will be able to read it, and it cannot be taken back.", "savefiletozenodo",
        { usertoken, author, affiliation, filename, title, description, contributors, keywords });
}

function saveFileToDataverse(usertoken, descr, server_url, dataset_id) {
    if (!isSecureServer(server_url)) {
        return;
    }
    saveOnline("Dataverse", "will be sent to " + server_url + ". Who can read it depends on that Dataverse.", "savefiletodataverse",
        { usertoken, descr, server_url, dataset_id });
}
