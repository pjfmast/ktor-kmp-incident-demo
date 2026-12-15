/**
 * Web worker behind Room 3 in the browser (androidx.sqlite WebWorkerSQLiteDriver).
 *
 * Adapted from the AndroidX reference worker (sqlite/sqlite-web-worker-test/web-worker/worker.js,
 * Copyright 2026 The Android Open Source Project, Apache License 2.0). It implements the same
 * message protocol ('open', 'prepare', 'step', 'close'), with one change: the databases are stored
 * with SQLite's "opfs-sahpool" VFS instead of OpfsDb. That VFS needs no cross-origin isolation
 * (COOP/COEP headers), which would also block the OpenStreetMap tiles. The data lives in the
 * browser's Origin Private File System, per site; a second tab of the app has to wait until the
 * first one is closed.
 */
import sqlite3InitModule from './sqlite/index.mjs';

let sqlite3 = null;
let pool = null;

const databases = new Map(); // databaseId -> database
const statements = new Map(); // statementId -> statement
let nextDatabaseId = 0;
let nextStatementId = 0;

function openRequest(id, requestData) {
    try {
        const newDatabaseId = nextDatabaseId++;
        // opfs-sahpool file names are absolute
        const fileName = requestData.fileName.startsWith('/') ? requestData.fileName : '/' + requestData.fileName;
        databases.set(newDatabaseId, new pool.OpfsSAHPoolDb(fileName));
        postMessage({'id': id, data: {'databaseId': newDatabaseId}});
    } catch (error) {
        postMessage({'id': id, error: error.message});
    }
}

function prepareRequest(id, requestData) {
    try {
        const database = databases.get(requestData.databaseId);
        if (!database) {
            postMessage({'id': id, error: "Invalid database ID: " + requestData.databaseId});
            return;
        }
        const newStatementId = nextStatementId++;
        const statement = database.prepare(requestData.sql);
        statements.set(newStatementId, statement);
        const columnNames = [];
        for (let i = 0; i < statement.columnCount; i++) {
            columnNames.push(sqlite3.capi.sqlite3_column_name(statement, i));
        }
        postMessage({'id': id, data: {
            'statementId': newStatementId,
            'parameterCount': sqlite3.capi.sqlite3_bind_parameter_count(statement),
            'columnNames': columnNames
        }});
    } catch (error) {
        postMessage({'id': id, error: error.message});
    }
}

function stepRequest(id, requestData) {
    const statement = statements.get(requestData.statementId);
    if (!statement) {
        postMessage({'id': id, error: "Invalid statement ID: " + requestData.statementId});
        return;
    }
    try {
        const resultData = {'rows': [], 'columnTypes': []};
        statement.reset();
        statement.clearBindings();
        for (let i = 0; i < requestData.bindings.length; i++) {
            statement.bind(i + 1, requestData.bindings[i]);
        }
        while (statement.step()) {
            if (!resultData.columnTypes.length) {
                for (let i = 0; i < statement.columnCount; i++) {
                    resultData.columnTypes.push(sqlite3.capi.sqlite3_column_type(statement, i));
                }
            }
            resultData.rows.push(statement.get([]));
        }
        postMessage({'id': id, data: resultData});
    } catch (error) {
        postMessage({'id': id, error: error.message});
    }
}

function closeRequest(id, requestData) {
    if (requestData.statementId !== undefined && requestData.statementId != null) {
        const statement = statements.get(requestData.statementId);
        if (!statement) {
            postMessage({'id': id, error: "Invalid statement ID: " + requestData.statementId});
            return;
        }
        try {
            statement.finalize();
            statements.delete(requestData.statementId);
        } catch (error) {
            postMessage({'id': id, error: error.message});
        }
    }
    if (requestData.databaseId !== undefined && requestData.databaseId != null) {
        const database = databases.get(requestData.databaseId);
        if (!database) {
            postMessage({'id': id, error: "Invalid database ID: " + requestData.databaseId});
            return;
        }
        try {
            database.close();
            databases.delete(requestData.databaseId);
        } catch (error) {
            postMessage({'id': id, error: error.message});
        }
    }
}

const commandMap = {'open': openRequest, 'prepare': prepareRequest, 'step': stepRequest, 'close': closeRequest};

function handleMessage(e) {
    const requestMsg = e.data;
    if (requestMsg.data == null) {
        postMessage({'id': requestMsg.id, 'error': "Invalid request, missing 'data'."});
        return;
    }
    const handler = commandMap[requestMsg.data.cmd];
    if (handler) {
        handler(requestMsg.id, requestMsg.data);
    } else {
        postMessage({'id': requestMsg.id, 'error': "Invalid request, unknown command: '" + requestMsg.data.cmd + "'."});
    }
}

// Requests that arrive while SQLite is still loading wait in this queue
const messageQueue = [];
let initError = null;
onmessage = (e) => {
    if (initError) {
        postMessage({'id': e.data.id, 'error': initError});
    } else if (!pool) {
        messageQueue.push(e);
    } else {
        handleMessage(e);
    }
};

sqlite3InitModule()
    .then(instance => {
        sqlite3 = instance;
        return sqlite3.installOpfsSAHPoolVfs({name: 'incidents-sahpool'});
    })
    .then(poolUtil => {
        pool = poolUtil;
        while (messageQueue.length > 0) handleMessage(messageQueue.shift());
    })
    .catch(error => {
        // e.g. no OPFS (old browser, private mode in some browsers): every request gets this error
        initError = 'SQLite could not start in this browser: ' + error.message;
        while (messageQueue.length > 0) {
            const e = messageQueue.shift();
            postMessage({'id': e.data.id, 'error': initError});
        }
    });
