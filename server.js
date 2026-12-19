'use strict';
const express = require('express');
const cors = require('cors');

const app = express();
app.use(cors());
app.use(express.json());

const places = [
  { id: 'station', name: 'محطة قطار الفيوم', lat: 29.3084, lng: 30.8418 },
  { id: 'cairo_stand', name: 'موقف القاهرة', lat: 29.31, lng: 30.84 },
  { id: 'hospital', name: 'مستشفى الفيوم العام', lat: 29.3105, lng: 30.844 },
  { id: 'university', name: 'جامعة الفيوم', lat: 29.319, lng: 30.87 },
  { id: 'sinnuris', name: 'سنورس', lat: 29.4134, lng: 30.8664 },
  { id: 'itsa', name: 'إطسا', lat: 29.2333, lng: 30.85 },
  { id: 'tamiya', name: 'طامية', lat: 29.4833, lng: 30.9667 },
  { id: 'tunis', name: 'قرية تونس', lat: 29.4678, lng: 30.5844 },
  { id: 'qarun', name: 'بحيرة قارون', lat: 29.47, lng: 30.6 },
  { id: 'rayan', name: 'وادي الريان', lat: 29.18, lng: 30.38 },
];

app.get('/places', (req, res) => res.json(places));
app.get('/health', (req, res) => res.json({ ok: true, service: 'fayoum-ride-api' }));

const port = process.env.PORT || 3000;
app.listen(port, () => console.log(`fayoum-ride-api listening on ${port}`));
