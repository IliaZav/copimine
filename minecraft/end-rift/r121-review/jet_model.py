import json
MODEL='assets/copimine/models/item/kiln_lava_tongue.json'
def model(original):
    q=json.loads(original);assert len(q['elements'])==7
    names=q['textures'];assert all(k in names for k in ('lava','heat','glow','cinder'))
    # One opaque actual core from all directions. In the previous model the
    # glow was entirely enclosed; only black, thin outer edges were ever visible.
    # Non-overlapping outer strips reveal the surface as the authored jet curves.
    def cub(a,b,key):
        return {'from':a,'to':b,'shade':False,'light_emission':15,
            'faces':{f:{'texture':'#'+key} for f in ('up','down','north','south','east','west')}}
    q['elements']=[
       cub([3.5,0,3.8],[12.5,16,12.2],'glow'),
       cub([3.7,0,2.4],[10.3,16,3.8],'lava'),cub([6.7,0,12.2],[12.0,16,13.6],'lava'),
       cub([1.7,0,4.9],[3.5,16,10.8],'lava'),cub([12.5,0,4.0],[14.2,16,10.7],'heat'),
       cub([5.0,0,1.8],[7.7,10,2.4],'glow'),cub([8.1,5,13.6],[10.8,16,14.4],'glow'),
       cub([2.4,1.1,10.9],[3.5,7.2,12.2],'heat'),cub([12.5,9.0,10.8],[13.2,15.2,12.0],'lava')]
    return (json.dumps(q,separators=(',',':'))+'\n').encode()
