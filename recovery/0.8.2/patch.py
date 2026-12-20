#!/usr/bin/env python3
"""Patch only 0.8.1's manifest and helper DEX; leave original features and tile keys intact."""
import argparse, struct, zipfile, hashlib
from pathlib import Path
U16=lambda b,p: struct.unpack_from('<H',b,p)[0]
U32=lambda b,p: struct.unpack_from('<I',b,p)[0]
def write32(b,p,v): struct.pack_into('<I',b,p,v)
def split_chunks(b):
    pos=8; chunks=[]
    while pos<len(b):
        t,h,n=struct.unpack_from('<HHI',b,pos)
        assert n>=h and h>=8 and pos+n<=len(b)
        chunks.append(bytearray(b[pos:pos+n]));pos+=n
    assert pos==len(b)
    return chunks
def patch_manifest(b):
    chunks=split_chunks(b)
    pool=chunks[0]
    assert U16(pool,0)==1 and U16(pool,2)==28 and U32(pool,12)==0 and U32(pool,16)==0
    count=U32(pool,8); start=U32(pool,20)
    offsets=[U32(pool,28+4*i) for i in range(count)]
    data=bytearray(pool[start:])
    strings=[]
    for offset in offsets:
        n=U16(data,offset)
        assert n<32768
        strings.append(data[offset+2:offset+2+n*2].decode('utf-16le'))
    def index(s):
        if s in strings:return strings.index(s)
        offsets.append(len(data));strings.append(s)
        encoded=s.encode('utf-16le')
        data.extend(struct.pack('<H',len(encoded)//2)+encoded+b'\x00\x00')
        return len(strings)-1
    def name(node):
        return strings[U32(node,20)]
    def attr(node,key):
        base=16+U16(node,24); stride=U16(node,26)
        assert stride==20
        found=[]
        for i in range(U16(node,28)):
            p=base+i*stride
            if strings[U32(node,p+4)]==key:found.append(p)
        assert len(found)==1,(name(node),key)
        return found[0]
    def get(node,key):
        p=attr(node,key); v=U32(node,p+16)
        return strings[v] if node[p+15]==3 else v
    def string(node,key,s):
        p=attr(node,key);i=index(s);assert node[p+15]==3
        write32(node,p+8,i);write32(node,p+16,i)
    def integer(node,key,v):
        p=attr(node,key);assert node[p+15] in (0x10,0x12)
        write32(node,p+8,0xffffffff);write32(node,p+16,v)
    def find(kind,key=None,value=None):
        for i,node in enumerate(chunks):
            if U16(node,0)==0x102 and name(node)==kind and (key is None or get(node,key)==value): return i
        raise AssertionError((kind,key,value))
    root=chunks[find('manifest')]
    assert get(root,'versionName')=='0.8.1' and get(root,'versionCode')==36 and get(root,'package')=='be.foscwidgets'
    string(root,'versionName','0.8.2');integer(root,'versionCode',37)
    perm_idx=find('uses-permission','name','android.permission.REQUEST_INSTALL_PACKAGES')
    perm=chunks[perm_idx];perm_end=chunks[perm_idx+1]
    assert U16(perm_end,0)==0x103 and name(perm_end)=='uses-permission'
    newperms=[]
    for value in ('android.permission.INTERNET','android.permission.ACCESS_NETWORK_STATE','android.permission.RECEIVE_BOOT_COMPLETED'):
        n=bytearray(perm);string(n,'name',value);newperms += [n,bytearray(perm_end)]
    chunks[perm_idx+2:perm_idx+2]=newperms
    activity_idx=find('activity','name','be.foscwidgets.BadgeSetupActivity')
    activity=bytearray(chunks[activity_idx]);activity_end=bytearray(chunks[activity_idx+1])
    assert U16(activity_end,0)==0x103 and name(activity_end)=='activity'
    string(activity,'name','be.foscwidgets.MailActivity')
    svc=bytearray(chunks[find('service','name','be.foscwidgets.BadgeListener')])
    end=next(bytearray(x) for x in chunks if U16(x,0)==0x103 and name(x)=='service')
    string(svc,'name','be.foscwidgets.MailCheckJob');string(svc,'permission','android.permission.BIND_JOB_SERVICE');integer(svc,'exported',0xffffffff)
    chunks[activity_idx+2:activity_idx+2]=[activity,activity_end,svc,end]
    # Only value strings have been appended. Original resource map and all referenced IDs stay the same.
    while len(data)%4:data.append(0)
    head=bytearray(pool[:28]);write32(head,8,len(offsets));write32(head,20,28+4*len(offsets))
    newpool=head+struct.pack('<'+'I'*len(offsets),*offsets)+data;write32(newpool,4,len(newpool))
    chunks[0]=newpool
    out=bytearray(b[:8])+b''.join(chunks);write32(out,4,len(out));return bytes(out)
def build(base, dex, output):
    with zipfile.ZipFile(base) as src,zipfile.ZipFile(output,'w') as dst:
        assert src.testzip() is None
        for e in src.infolist():
            if e.filename in ('AndroidManifest.xml','classes2.dex') or e.filename.upper().startswith('META-INF/') and e.filename.upper().endswith(('.RSA','.SF','.DSA','.EC','MANIFEST.MF')): continue
            dst.writestr(e,src.read(e.filename))
        dst.writestr('AndroidManifest.xml',patch_manifest(src.read('AndroidManifest.xml')),compress_type=zipfile.ZIP_DEFLATED)
        dst.writestr('classes2.dex',Path(dex).read_bytes(),compress_type=zipfile.ZIP_DEFLATED)
    with zipfile.ZipFile(base) as src,zipfile.ZipFile(output) as dst:
        assert dst.testzip() is None
        for p in ('classes.dex','resources.arsc','assets/tile-template.apk'):
            assert hashlib.sha256(src.read(p)).digest()==hashlib.sha256(dst.read(p)).digest(),p
if __name__=='__main__':
    p=argparse.ArgumentParser();p.add_argument('base');p.add_argument('dex');p.add_argument('output');a=p.parse_args()
    build(a.base,a.dex,a.output)
