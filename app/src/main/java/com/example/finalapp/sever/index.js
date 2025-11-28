const express = require('express');
const bodyParser = require('body-parser');
const fs = require('fs');
const path = require('path');

const app = express();
app.use(bodyParser.json({limit: '20mb'}));
app.use(require('cors')());

let uploads = [];

// privacy policy and listing at /
app.get('/', (req, res) => {
    let html = `<html><head><meta charset="utf-8"><title>BT Photo Recorder - server</title></head><body>`;
    html += `<h1>Privacy Policy</h1>`;
    html += `<p>This server stores photo thumbnails and basic sensor readings (light, proximity). We store device names and UUIDs only for demonstration. We do not sell or share data. Use for demo only.</p>`;
    html += `<h2>Uploaded photos</h2>`;
    uploads.forEach((u, idx) => {
        html += `<div style="border:1px solid #ccc;margin:8px;padding:8px">`;
        html += `<h3>#${idx+1} - ${new Date(u.timestamp).toLocaleString()}</h3>`;
        html += `<p>LocalLight: ${u.localLight} LocalProximity: ${u.localProximity}</p>`;
        html += `<p>RemoteDevice: ${u.remoteDeviceName} (${u.remoteUUID})</p>`;
        if (u.imageBase64) {
            html += `<img src="data:image/jpeg;base64,${u.imageBase64}" style="max-width:300px"/><br/>`;
        }
        html += `</div>`;
    });
    html += `<form method="POST" action="/clear"><button type="submit">Server: Clear history</button></form>`;
    html += `</body></html>`;
    res.send(html);
});

app.post('/upload', (req, res) => {
    const body = req.body;
    uploads.unshift(body);
    // optionally save image file
    res.json({ok: true});
});

app.post('/clear', (req, res) => {
    uploads = [];
    res.json({ok: true});
});

const port = process.env.PORT || 3000;
app.listen(port, () => console.log('Server listening on ' + port));
