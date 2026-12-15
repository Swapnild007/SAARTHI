"""RAG evidence contract. Browser retrieves bounded excerpts; backend attaches provenance."""
import re
from pydantic import BaseModel, Field

class Passage(BaseModel):
    title: str = Field(min_length=1,max_length=160)
    chunk: int = Field(ge=1,le=1000)
    text: str = Field(min_length=1,max_length=1200)

def context(passages):
    return [{"id":f"R{i}","title":p.title,"chunk":p.chunk,"text":p.text}
            for i,p in enumerate(passages[:5],1)]

def evidence(passages, reply):
    if not passages:
        return None
    items=context(passages)
    labels={x["id"] for x in items}
    refs=set(re.findall(r"\[(R\d+)\]",reply))
    return {"method":"local-bm25","passages":[{**x,"cited":x["id"] in refs} for x in items],
            "citation_status":"unknown_marker" if refs-labels else "markers_present" if refs else "no_markers"}
