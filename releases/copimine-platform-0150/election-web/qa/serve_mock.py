"""Private loopback-only browser QA. Does not read real credentials or connect to live sites."""
import uvicorn
from starlette.responses import RedirectResponse
from site_fixture import ORIGIN, app_for, mock_fabric

if __name__=='__main__':
    with mock_fabric() as (game,port):
        app,_=app_for(port)
        @app.get('/__fixture_login')
        def fake_login():
            game['snapshot']['revision']=32
            game['snapshot']['phase']='COUNTING'
            game['receipts'].clear()
            game['mutations'].clear()
            response=RedirectResponse('/admin/elections',303)
            response.set_cookie('cm_site_session','fake-login',httponly=True,samesite='lax')
            return response
        uvicorn.run(app,host='127.0.0.1',port=8805,log_level='warning')
