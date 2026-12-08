# Register of Charities API – Reference Data (summary of v1)

This file lists the fixed values the API uses for classifications, areas of operation and constituencies.

## Classifications (GetCharityWhoWhatHow, `who_what_where`)
Classifications come in three types: **What** the charity does, **Who** it helps and **How** it operates. A charity must choose at least one of each and can choose several. In `classification_code`, the first digit gives the type: 1 = What, 2 = Who, 3 = How.

### What (1xx)
| Code | Description |
|---|---|
| 101 | General charitable purposes |
| 102 | Education / training |
| 103 | The advancement of health or saving of lives |
| 104 | Disability |
| 105 | The prevention or relief of poverty |
| 106 | Overseas aid / famine relief |
| 107 | Accommodation / housing |
| 108 | Religious activities |
| 109 | Arts / culture / heritage / science |
| 110 | Amateur sport |
| 111 | Animals |
| 112 | Environment / conservation / heritage |
| 113 | Economic / community development / employment |
| 114 | Armed forces / emergency service efficiency |
| 115 | Human rights / religious or racial harmony / equality or diversity |
| 116 | Recreation |
| 117 | Other charitable purposes |

### Who (2xx)
| Code | Description |
|---|---|
| 201 | Children / young people |
| 202 | Elderly / old people |
| 203 | People with disabilities |
| 204 | People of a particular ethnic or racial origin |
| 205 | Other charities or voluntary bodies |
| 206 | Other defined groups |
| 207 | The general public / mankind |

### How (3xx)
| Code | Description |
|---|---|
| 301 | Makes grants to individuals |
| 302 | Makes grants to organisations |
| 303 | Provides other finance |
| 304 | Provides human resources |
| 305 | Provides buildings / facilities / open space |
| 306 | Provides services |
| 307 | Provides advocacy / advice / information |
| 308 | Sponsors or undertakes research |
| 309 | Acts as an umbrella or resource body |
| 310 | Other charitable activities |

## Area of Operation
- **Inside England and Wales**, a charity lists **either** up to 10 local authorities **or** one or more regions, never both. Charities working in more than 10 local authorities pick a region instead.
- **Outside England and Wales**, a charity lists every country it works in.

### Local authorities
There are about 170 local authorities. Each one has:
- `local_authority`: the name, for example "Leeds City", "Cardiff" or "Camden"
- `metropolitan_county`: blank for most; otherwise Greater London, Greater Manchester, Merseyside, South Yorkshire, Tyne And Wear, West Midlands or West Yorkshire
- `welsh_ind`: `1` for the 22 Welsh authorities (Cardiff, Swansea, Gwynedd, Powys and others); `0` for English ones

### Regions
- Throughout England
- Throughout England And Wales
- Throughout London
- Throughout Wales

### Countries
About 240 countries and territories. Each has a `country` and a `continent`. The continents are:
Africa, Antarctica, Asia, Europe, North America, Oceania and South America.

Notes:
- Scotland and Northern Ireland are listed as countries under Europe, because they are outside England and Wales.
- Some individual emirates are listed separately, such as Dubai, Abu Dhabi and Ajman.

## Constituencies (GetCharityConstituency)
- The constituency comes from the postcode of the charity's contact address.
- The list holds about 650 UK parliamentary constituencies, from Aberavon to York Outer, and covers all four UK nations.
- The original PDF has the full list.
